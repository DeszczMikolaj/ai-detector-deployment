package detector.admin.aws;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import detector.admin.application.port.InferenceReleasePort.SmokeTestFailedException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.InvokeRequest;
import software.amazon.awssdk.services.lambda.model.InvokeResponse;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Rozgrzanie i test dymny wersji Lambdy wywoływanej bezpośrednio, z pominięciem API Gateway (ADR-0023, pkt 4) —
 * te same sprawdzenia co {@code scripts/deploy_inference.py}: 3 oceny tekstu kontrolnego (etykieta,
 * prawdopodobieństwo, 5 cech wyjaśnienia, wersja modelu) i odrzucenie pustego tekstu (400).
 * Po kontrakcie 1.1 (M04) sprawdzenia trzeba dostosować.
 */
class LambdaSmokeTest {

    static final String CONTROL_TEXT = "Wczoraj wieczorem poszedłem do kina. Film był długi, ale bardzo ciekawy i dobrze "
            + "zagrany. Po seansie rozmawialiśmy o nim jeszcze przez godzinę, siedząc w małej kawiarni na rogu ulicy.";
    static final int EVALUATIONS = 3;

    private static final Logger log = LoggerFactory.getLogger(LambdaSmokeTest.class);
    private static final Set<String> LABELS = Set.of("ai", "human");
    private static final JsonMapper JSON = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private final LambdaClient lambda;
    private final String function;
    private final Duration invokeTimeout;
    private final int warmUpAttempts;
    private final Duration warmUpDelay;
    private final Sleeper sleeper;

    LambdaSmokeTest(LambdaClient lambda, AwsProperties properties) {
        this(lambda, properties.inferenceFunction(), properties.invokeTimeout(), 6, Duration.ofSeconds(5), Sleeper.REAL);
    }

    LambdaSmokeTest(LambdaClient lambda, String function, Duration invokeTimeout, int warmUpAttempts,
                    Duration warmUpDelay, Sleeper sleeper) {
        this.lambda = lambda;
        this.function = function;
        this.invokeTimeout = invokeTimeout;
        this.warmUpAttempts = warmUpAttempts;
        this.warmUpDelay = warmUpDelay;
        this.sleeper = sleeper;
    }

    /** @throws SmokeTestFailedException wersja nie odpowiada albo odpowiada niezgodnie z kontraktem */
    void run(String version, String expectedModelVersion) {
        warmUp(version);
        for (int i = 1; i <= EVALUATIONS; i++) {
            Invocation result = invoke(version, CONTROL_TEXT);
            List<String> problems = result.ok() ? check(result.body(), expectedModelVersion) : List.of(result.describe());
            if (!problems.isEmpty()) {
                throw new SmokeTestFailedException("Test dymny wersji " + version + ", ocena " + i + ": "
                        + String.join("; ", problems));
            }
        }
        Invocation rejected = invoke(version, "   ");
        if (rejected.status() != 400) {
            throw new SmokeTestFailedException("Test dymny wersji " + version + ": pusty tekst powinien dać 400, jest "
                    + rejected.describe());
        }
        log.atInfo().addKeyValue("event", "inference_smoke_test_passed").addKeyValue("version", version)
                .log("Wersja {} przeszła test dymny", version);
    }

    private void warmUp(String version) {
        for (int attempt = 1; attempt <= warmUpAttempts; attempt++) {
            Invocation result = invoke(version, CONTROL_TEXT);
            if (result.ok()) {
                return;
            }
            log.atInfo().addKeyValue("event", "inference_warm_up_retry").addKeyValue("version", version)
                    .addKeyValue("attempt", attempt).log("Rozgrzewanie wersji {}: {}", version, result.describe());
            if (attempt < warmUpAttempts) {
                sleeper.sleep(warmUpDelay);
            }
        }
        throw new SmokeTestFailedException("Wersja " + version + " nie odpowiedziała poprawnie po " + warmUpAttempts
                + " próbach rozgrzania");
    }

    Invocation invoke(String version, String text) {
        try {
            String event = JSON.writeValueAsString(Map.of(
                    "body", JSON.writeValueAsString(Map.of("text", text)), "isBase64Encoded", false));
            InvokeResponse response = lambda.invoke(InvokeRequest.builder()
                    .functionName(function)
                    .qualifier(version)
                    .payload(SdkBytes.fromUtf8String(event))
                    .overrideConfiguration(o -> o.apiCallTimeout(invokeTimeout))
                    .build());
            String payload = response.payload() == null ? "" : response.payload().asUtf8String();
            if (response.functionError() != null) {
                return Invocation.failed("FunctionError: " + abbreviate(payload));
            }
            HttpResponse http = JSON.readValue(payload, HttpResponse.class);
            Evaluation body = http.body() == null ? null : JSON.readValue(http.body(), Evaluation.class);
            return new Invocation(http.statusCode() == 200, http.statusCode(), body, null);
        } catch (SdkException | JacksonException e) {
            return Invocation.failed(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    static List<String> check(Evaluation body, String expectedModelVersion) {
        if (body == null) {
            return List.of("odpowiedź bez treści");
        }
        List<String> problems = new ArrayList<>();
        if (!LABELS.contains(body.label())) {
            problems.add("label=" + body.label());
        }
        if (body.aiProbability() == null || body.aiProbability() < 0.0 || body.aiProbability() > 1.0) {
            problems.add("ai_probability=" + body.aiProbability());
        }
        if (body.explanation() == null || body.explanation().topFeatures() == null
                || body.explanation().topFeatures().size() != 5) {
            problems.add("explanation.top_features nie ma 5 elementów");
        }
        if (expectedModelVersion != null && !expectedModelVersion.equals(body.modelVersion())) {
            problems.add("model_version=" + body.modelVersion() + ", oczekiwano " + expectedModelVersion);
        }
        return problems;
    }

    private static String abbreviate(String text) {
        return text.length() > 300 ? text.substring(0, 300) + "…" : text;
    }

    record Invocation(boolean ok, int status, Evaluation body, String error) {
        static Invocation failed(String error) {
            return new Invocation(false, 0, null, error);
        }

        String describe() {
            return error != null ? error : "HTTP " + status;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record HttpResponse(int statusCode, String body) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Evaluation(String label, @JsonProperty("ai_probability") Double aiProbability, Explanation explanation,
                      @JsonProperty("model_version") String modelVersion) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Explanation(@JsonProperty("top_features") List<Object> topFeatures) {
    }
}
