package detector.admin.aws;

import detector.admin.application.port.ExternalServiceException;
import detector.admin.application.port.InferenceReleasePort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.Environment;
import software.amazon.awssdk.services.lambda.model.EnvironmentResponse;
import software.amazon.awssdk.services.lambda.model.FunctionConfiguration;
import software.amazon.awssdk.services.lambda.model.GetAliasRequest;
import software.amazon.awssdk.services.lambda.model.GetAliasResponse;
import software.amazon.awssdk.services.lambda.model.GetFunctionConfigurationRequest;
import software.amazon.awssdk.services.lambda.model.GetFunctionConfigurationResponse;
import software.amazon.awssdk.services.lambda.model.GetFunctionRequest;
import software.amazon.awssdk.services.lambda.model.GetFunctionResponse;
import software.amazon.awssdk.services.lambda.model.LastUpdateStatus;
import software.amazon.awssdk.services.lambda.model.PreconditionFailedException;
import software.amazon.awssdk.services.lambda.model.PublishVersionRequest;
import software.amazon.awssdk.services.lambda.model.ResourceConflictException;
import software.amazon.awssdk.services.lambda.model.ResourceNotFoundException;
import software.amazon.awssdk.services.lambda.model.State;
import software.amazon.awssdk.services.lambda.model.UpdateAliasRequest;
import software.amazon.awssdk.services.lambda.model.UpdateFunctionCodeRequest;
import software.amazon.awssdk.services.lambda.model.UpdateFunctionConfigurationRequest;

/**
 * release-client — jedyna implementacja procedury wydania usługi oceny (ADR-0023, ADR-0025).
 *
 * <p>Wydanie nowej wersji ({@link #release}): para championa z aliasu → {@code $LATEST} dostaje obraz i model
 * (z {@code RevisionId}) → {@code PublishVersion} (z {@code CodeSha256} i {@code RevisionId}) → rozgrzanie i test
 * dymny bezpośrednio na wersji → {@code UpdateAlias} z {@code RevisionId} odczytanym na początku → tag
 * {@code champion-N} w ECR. Błąd przed przełączeniem zostawia alias bez zmian.
 */
public class LambdaReleaseClient implements InferenceReleasePort {

    static final String MODEL_URI = "MODEL_URI";
    static final String MODEL_SHA256 = "MODEL_SHA256";

    private static final Logger log = LoggerFactory.getLogger(LambdaReleaseClient.class);
    private static final Pattern VERSION = Pattern.compile("[1-9][0-9]*");

    private final LambdaClient lambda;
    private final LambdaSmokeTest smokeTest;
    private final EcrChampionTagger tagger;
    private final String function;
    private final String alias;
    private final Sleeper sleeper;
    private final Clock clock;
    private final int pollAttempts;
    private final Duration pollDelay;

    LambdaReleaseClient(LambdaClient lambda, LambdaSmokeTest smokeTest, EcrChampionTagger tagger,
                        AwsProperties properties) {
        this(lambda, smokeTest, tagger, properties, Sleeper.REAL, Clock.systemUTC(), 90, Duration.ofSeconds(2));
    }

    LambdaReleaseClient(LambdaClient lambda, LambdaSmokeTest smokeTest, EcrChampionTagger tagger,
                        AwsProperties properties, Sleeper sleeper, Clock clock, int pollAttempts, Duration pollDelay) {
        this.lambda = lambda;
        this.smokeTest = smokeTest;
        this.tagger = tagger;
        this.function = properties.inferenceFunction();
        this.alias = properties.inferenceAlias();
        this.sleeper = sleeper;
        this.clock = clock;
        this.pollAttempts = pollAttempts;
        this.pollDelay = pollDelay;
    }

    @Override
    public ReleaseResult promote(PromoteRequest request) {
        return release(null, request.modelUri(), request.modelSha256(), "promote " + request.modelUri());
    }

    @Override
    public ReleaseResult releaseCode(String imageTag) {
        if (imageTag == null || !IMAGE_TAG.matcher(imageTag).matches()) {
            throw new IllegalArgumentException("Niepoprawny tag obrazu: " + imageTag);
        }
        GetAliasResponse current = readAlias();
        String championImage = call("odczyt wersji championa", () -> lambda.getFunction(GetFunctionRequest.builder()
                .functionName(function).qualifier(current.functionVersion()).build())).code().imageUri();
        String image = repository(championImage) + ":" + imageTag;
        try {
            tagger.requireImage(image);
        } catch (SdkException e) {
            throw new ExternalServiceException("Odczyt obrazu " + image + " nieudany: " + e.getMessage(), e);
        }
        return release(image, null, null, "code " + imageTag);
    }

    @Override
    public ReleaseResult releaseConfig() {
        return release(null, null, null, "config");
    }

    @Override
    public ReleaseResult rollback(String targetVersion) {
        if (targetVersion == null || !VERSION.matcher(targetVersion).matches()) {
            throw new IllegalArgumentException("Niepoprawny numer wersji: " + targetVersion);
        }
        Instant start = clock.instant();
        GetAliasResponse current = readAlias();
        GetFunctionResponse target;
        try {
            target = lambda.getFunction(GetFunctionRequest.builder().functionName(function).qualifier(targetVersion)
                    .build());
        } catch (ResourceNotFoundException e) {
            throw new IllegalArgumentException("Wersja " + targetVersion + " funkcji " + function + " nie istnieje", e);
        } catch (SdkException e) {
            throw new ExternalServiceException("Odczyt wersji " + targetVersion + " nieudany: " + e.getMessage(), e);
        }
        if (target.configuration().state() == State.FAILED) {
            throw new ExternalServiceException("Wersja " + targetVersion + " jest w stanie Failed: "
                    + target.configuration().stateReason());
        }
        String modelUri = environment(target.configuration()).get(MODEL_URI);

        smokeTest.run(targetVersion, modelVersion(modelUri));
        if (targetVersion.equals(current.functionVersion())) {
            log.atInfo().addKeyValue("event", "champion_alias_unchanged").addKeyValue("version", targetVersion)
                    .log("Alias {} już wskazuje wersję {}", alias, targetVersion);
        } else {
            switchAlias(current, targetVersion);
        }
        tagImage(target.code().resolvedImageUri(), targetVersion);
        return new ReleaseResult(targetVersion, current.functionVersion(), target.code().imageUri(), modelUri,
                Duration.between(start, clock.instant()));
    }

    /**
     * Ogólna procedura wydania nowej wersji (tab. 17): {@code null} oznacza „jak champion”. {@code promote} =
     * (obraz championa, nowy model); {@code code} = (nowy obraz, model championa) — #57.
     */
    ReleaseResult release(String imageUri, String modelUri, String modelSha256, String description) {
        Instant start = clock.instant();
        GetAliasResponse current = readAlias();
        GetFunctionResponse champion = call("odczyt wersji championa", () -> lambda.getFunction(
                GetFunctionRequest.builder().functionName(function).qualifier(current.functionVersion()).build()));
        Map<String, String> championEnv = environment(champion.configuration());

        String image = imageUri != null ? imageUri : champion.code().imageUri();
        String model = modelUri != null ? modelUri : championEnv.get(MODEL_URI);
        String sha = modelUri != null ? modelSha256 : championEnv.get(MODEL_SHA256);

        String version = publish(image, model, sha, description);
        smokeTest.run(version, modelVersion(model));
        switchAlias(current, version);
        if (imageUri == null) {
            tagImage(champion.code().resolvedImageUri(), version);
        } else {
            GetFunctionResponse published = call("odczyt nowej wersji", () -> lambda.getFunction(
                    GetFunctionRequest.builder().functionName(function).qualifier(version).build()));
            tagImage(published.code().resolvedImageUri(), version);
        }
        return new ReleaseResult(version, current.functionVersion(), image, model,
                Duration.between(start, clock.instant()));
    }

    private String publish(String image, String modelUri, String modelSha256, String description) {
        GetFunctionResponse latest = call("odczyt $LATEST",
                () -> lambda.getFunction(GetFunctionRequest.builder().functionName(function).build()));
        String revision = latest.configuration().revisionId();
        if (!image.equals(latest.code().imageUri())) {
            String codeRevision = revision;
            guarded(() -> lambda.updateFunctionCode(UpdateFunctionCodeRequest.builder()
                    .functionName(function).imageUri(image).revisionId(codeRevision).build()));
            revision = awaitUpdated().revisionId();
        }

        Map<String, String> variables = new HashMap<>(environment(latest.configuration()));
        variables.put(MODEL_URI, modelUri);
        if (modelSha256 == null) {
            variables.remove(MODEL_SHA256);
        } else {
            variables.put(MODEL_SHA256, modelSha256);
        }
        String configRevision = revision;
        guarded(() -> lambda.updateFunctionConfiguration(UpdateFunctionConfigurationRequest.builder()
                .functionName(function)
                .environment(Environment.builder().variables(variables).build())
                .revisionId(configRevision)
                .build()));
        GetFunctionConfigurationResponse updated = awaitUpdated();

        String version = guarded(() -> lambda.publishVersion(PublishVersionRequest.builder()
                .functionName(function)
                .codeSha256(updated.codeSha256())
                .revisionId(updated.revisionId())
                .description(description.length() > 256 ? description.substring(0, 256) : description)
                .build())).version();
        awaitActive(version);
        log.atInfo().addKeyValue("event", "inference_version_published").addKeyValue("version", version)
                .addKeyValue("image_uri", image).addKeyValue("model_uri", modelUri)
                .log("Opublikowano wersję {} ({})", version, description);
        return version;
    }

    private void switchAlias(GetAliasResponse current, String version) {
        guarded(() -> lambda.updateAlias(UpdateAliasRequest.builder()
                .functionName(function).name(alias).functionVersion(version).revisionId(current.revisionId())
                .build()));
        log.atInfo().addKeyValue("event", "champion_alias_switched")
                .addKeyValue("previous_version", current.functionVersion()).addKeyValue("version", version)
                .log("Alias {}: wersja {} → {}", alias, current.functionVersion(), version);
    }

    private void tagImage(String resolvedImageUri, String version) {
        try {
            tagger.tag(resolvedImageUri, version);
        } catch (RuntimeException e) {
            // Alias już przełączony — błąd tagu nie cofa wydania, ale bez tagu obraz może wygasnąć (U-22).
            log.atError().addKeyValue("event", "champion_image_tag_failed").addKeyValue("version", version)
                    .log("Obraz wersji {} bez tagu champion-{}: {}", version, version, e.getMessage());
        }
    }

    private GetAliasResponse readAlias() {
        return call("odczyt aliasu " + alias,
                () -> lambda.getAlias(GetAliasRequest.builder().functionName(function).name(alias).build()));
    }

    private GetFunctionConfigurationResponse awaitUpdated() {
        for (int attempt = 1; attempt <= pollAttempts; attempt++) {
            GetFunctionConfigurationResponse config = call("odczyt stanu $LATEST", () -> lambda.getFunctionConfiguration(
                    GetFunctionConfigurationRequest.builder().functionName(function).build()));
            LastUpdateStatus status = config.lastUpdateStatus();
            if (status == null || status == LastUpdateStatus.SUCCESSFUL) {
                return config;
            }
            if (status == LastUpdateStatus.FAILED) {
                throw new ExternalServiceException("Aktualizacja $LATEST nieudana: " + config.lastUpdateStatusReason());
            }
            sleeper.sleep(pollDelay);
        }
        throw new ExternalServiceException("Aktualizacja $LATEST nie zakończyła się w oczekiwanym czasie");
    }

    private void awaitActive(String version) {
        for (int attempt = 1; attempt <= pollAttempts; attempt++) {
            GetFunctionConfigurationResponse config = call("odczyt stanu wersji " + version, () -> lambda.getFunctionConfiguration(
                    GetFunctionConfigurationRequest.builder().functionName(function).qualifier(version).build()));
            if (config.state() == State.ACTIVE) {
                return;
            }
            if (config.state() == State.FAILED) {
                throw new ExternalServiceException("Wersja " + version + " w stanie Failed: " + config.stateReason());
            }
            sleeper.sleep(pollDelay);
        }
        throw new ExternalServiceException("Wersja " + version + " nie stała się aktywna w oczekiwanym czasie");
    }

    /** Zmiany funkcji i aliasu: konflikt RevisionId (412) albo trwająca cudza aktualizacja (409) = konflikt wydania. */
    private <T> T guarded(Supplier<T> change) {
        try {
            return change.get();
        } catch (PreconditionFailedException | ResourceConflictException e) {
            throw new ReleaseConflictException("Funkcja " + function + " albo alias " + alias
                    + " zmienione w trakcie wydania — przerwano, alias bez zmian: " + e.getMessage(), e);
        } catch (SdkException e) {
            throw new ExternalServiceException("Wydanie przerwane: " + e.getMessage(), e);
        }
    }

    private static <T> T call(String what, Supplier<T> read) {
        try {
            return read.get();
        } catch (SdkException e) {
            throw new ExternalServiceException(what + " nieudany: " + e.getMessage(), e);
        }
    }

    private static Map<String, String> environment(FunctionConfiguration config) {
        EnvironmentResponse environment = config.environment();
        return environment == null ? Map.of() : environment.variables();
    }

    /**
     * Repozytorium obrazu bez tagu i digestu; tag szukany jest za ostatnim {@code /}, bo port rejestru też ma dwukropek.
     * {@code …/ai-text-detector/inference:abc1234} → {@code …/ai-text-detector/inference}.
     */
    static String repository(String imageUri) {
        int at = imageUri.indexOf('@');
        String withoutDigest = at < 0 ? imageUri : imageUri.substring(0, at);
        int colon = withoutDigest.lastIndexOf(':');
        return colon > withoutDigest.lastIndexOf('/') ? withoutDigest.substring(0, colon) : withoutDigest;
    }

    /** {@code s3://bucket/models/v2/} → {@code v2} — wersja modelu w odpowiedzi usługi oceny. */
    static String modelVersion(String modelUri) {
        if (modelUri == null) {
            return null;
        }
        String trimmed = modelUri.endsWith("/") ? modelUri.substring(0, modelUri.length() - 1) : modelUri;
        return trimmed.substring(trimmed.lastIndexOf('/') + 1);
    }
}
