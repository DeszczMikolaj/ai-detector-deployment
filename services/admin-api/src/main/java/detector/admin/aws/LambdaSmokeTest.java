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
 * bez nagłówka X-Origin-Verify: usługa oceny nie sprawdza go przy wywołaniu przez IAM (zdarzenie bez requestContext);
 * te same sprawdzenia co {@code scripts/deploy_inference.py}: 3 oceny tekstu kontrolnego według kontraktu 1.1
 * ({@code schema_version}, kategoria, prawdopodobieństwo, 5 cech wyjaśnienia, wersja modelu) i odrzucenie pustego
 * tekstu (400).
 */
class LambdaSmokeTest {

    /**
     * Kopia {@code contracts/inference/smoke-text.txt} (ten sam tekst w {@code scripts/deploy_inference.py} i
     * {@code deploy.yml}): polski, ponad 300 tokenów — krótszy dostałby 422 TEXT_TOO_SHORT (WF-C-02).
     */
    static final String CONTROL_TEXT = """
            W sobotę rano wyruszyliśmy z Karpacza w stronę schroniska pod Śnieżką. Prognoza zapowiadała słońce, ale już przy pierwszym podejściu okazało się, że w górach pogoda zmienia się szybciej, niż przewidują to jakiekolwiek aplikacje. Mgła zeszła nisko, wiatr przybrał na sile, a szlak w kilku miejscach był pokryty cienką warstwą lodu. Zatrzymaliśmy się więc na krótką naradę i postanowiliśmy iść dalej, ale wolniej, z większymi odstępami i z raczkami założonymi na buty.

            Po dwóch godzinach marszu dotarliśmy do schroniska, gdzie gospodarz poczęstował nas gorącą herbatą z sokiem malinowym. Przy drewnianym stole siedziała grupa studentów z Wrocławia, którzy od rana liczyli ptaki dla stacji badawczej. Opowiadali, że zimą najłatwiej zobaczyć tu orzechówki i gile, a przy odrobinie szczęścia także pomurnika, który wspina się po skałach jak mała, szara mysz z czerwonymi skrzydłami.

            Rozmowa szybko zeszła na temat bezpieczeństwa. Jeden z ratowników, który akurat wpadł się ogrzać, przypomniał, że większość wypadków zdarza się nie na najtrudniejszych odcinkach, lecz podczas zejścia, gdy zmęczenie odbiera ostrożność. Radził, żeby zawsze zostawiać w schronisku informację o planowanej trasie i godzinie powrotu, a telefon trzymać w wewnętrznej kieszeni, bo na mrozie bateria rozładowuje się w kilkanaście minut.

            Wracaliśmy już po południu, kiedy mgła się podniosła i zobaczyliśmy całą dolinę skąpaną w pomarańczowym świetle. Zatrzymaliśmy się na grani, żeby zrobić kilka zdjęć, choć żadne z nich nie oddawało tego, co widzieliśmy na własne oczy. Do Karpacza zeszliśmy tuż przed zmrokiem, zmęczeni, przemarznięci i bardzo zadowoleni z tego, że nie zrezygnowaliśmy przy pierwszej przeszkodzie.

            Wieczorem, przy kolacji w małym pensjonacie, zaczęliśmy planować kolejną wyprawę, tym razem na Szrenicę, z noclegiem w schronisku i wczesnym wyjściem na wschód słońca. Tym razem zabierzemy cieplejsze rękawice, zapasową latarkę i termos, a trasę sprawdzimy wcześniej w komunikatach ratowników, żeby góry nie zaskoczyły nas po raz drugi.
            """;
    static final int EVALUATIONS = 3;

    private static final Logger log = LoggerFactory.getLogger(LambdaSmokeTest.class);
    private static final Set<String> CATEGORIES = Set.of("human_style", "ambiguous", "ai_style");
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
        if (body.schemaVersion() == null || !body.schemaVersion().startsWith("1.")) {
            problems.add("schema_version=" + body.schemaVersion());
        }
        Document document = body.document() == null ? new Document(null, null) : body.document();
        if (document.category() == null || !CATEGORIES.contains(document.category())) {  // Set.of: contains(null) → NPE
            problems.add("document.category=" + document.category());
        }
        if (document.aiProbability() == null || document.aiProbability() < 0.0 || document.aiProbability() > 1.0) {
            problems.add("document.ai_probability=" + document.aiProbability());
        }
        if (body.explanation() == null || body.explanation().topFeatures() == null
                || body.explanation().topFeatures().size() != 5) {
            problems.add("explanation.top_features nie ma 5 elementów");
        }
        String modelVersion = body.model() == null ? null : body.model().version();
        if (expectedModelVersion != null && !expectedModelVersion.equals(modelVersion)) {
            problems.add("model.version=" + modelVersion + ", oczekiwano " + expectedModelVersion);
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

    /** Pola odpowiedzi 200 kontraktu 1.1 sprawdzane w teście dymnym (contracts/inference/evaluate-response). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Evaluation(@JsonProperty("schema_version") String schemaVersion, Model model, Document document,
                      Explanation explanation) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Model(String version) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Document(String category, @JsonProperty("ai_probability") Double aiProbability) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Explanation(@JsonProperty("top_features") List<Object> topFeatures) {
    }
}
