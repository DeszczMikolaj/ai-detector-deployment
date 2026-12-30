package detector.admin.events;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sprawdza wiadomość {@code inference-log.v1}: pola i wzorce ze schematu ({@code contracts/pipeline/}) oraz
 * niezmienniki z README kontraktów — wektor cech o długości schematu cech i tylko liczby skończone, nazwy cech
 * z tego schematu, {@code token_count = null} wtedy i tylko wtedy, gdy {@code error_code = TEXT_TOO_LONG}.
 *
 * <p>Wszystkie pola kontraktu muszą być obecne (przy odrzuceniu z wartością {@code null}); nieznane pola są pomijane,
 * bo schemat jest otwarty, a do bazy trafiają tylko pola {@link InferenceLogMessage}.
 */
public final class InferenceLogParser {

    static final String TEXT_TOO_LONG = "TEXT_TOO_LONG";
    static final int MAX_TOP_FEATURES = 5;

    private static final List<String> REQUIRED = List.of("schema_version", "request_id", "created_at",
            "model_version", "feature_schema_version", "text_sha256", "char_count", "token_count", "error_code",
            "ai_probability", "logit", "category", "out_of_distribution", "ood_features", "top_features", "features",
            "window_count", "mixed_content_flag", "cold_start", "processing_ms");
    private static final List<String> RESULT_FIELDS = List.of("ai_probability", "logit", "category",
            "out_of_distribution", "features", "window_count", "mixed_content_flag");
    private static final Set<String> CATEGORIES = Set.of("human_style", "ambiguous", "ai_style");

    private static final Pattern SCHEMA_VERSION = Pattern.compile("^1\\.(0|[1-9][0-9]*)$");
    private static final Pattern REQUEST_ID =
            Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");
    private static final Pattern TIMESTAMP =
            Pattern.compile("^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,9})?Z$");
    private static final Pattern MODEL_VERSION = Pattern.compile("^v[1-9][0-9]*(\\.[1-9][0-9]*)?$");
    private static final Pattern FEATURE_SCHEMA_VERSION = Pattern.compile("^[1-9][0-9]*$");
    private static final Pattern SHA256 = Pattern.compile("^[0-9a-f]{64}$");
    private static final Pattern ERROR_CODE = Pattern.compile("^[A-Z][A-Z0-9_]*$");

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Function<String, Optional<List<String>>> featureNames;

    /** @param featureNames nazwy cech w kolejności wektora dla wersji schematu cech ({@code core.feature_schema}) */
    public InferenceLogParser(Function<String, Optional<List<String>>> featureNames) {
        this.featureNames = featureNames;
    }

    public InferenceLogMessage parse(String body) {
        JsonNode doc;
        try {
            doc = JSON.readTree(body);
        } catch (JacksonException e) {
            throw new InvalidMessageException("treść nie jest dokumentem JSON");
        }
        if (doc == null || !doc.isObject()) {
            throw new InvalidMessageException("treść nie jest obiektem JSON");
        }
        for (String field : REQUIRED) {
            if (!doc.has(field)) {
                throw new InvalidMessageException("brak pola " + field);
            }
        }
        matching(doc, "schema_version", SCHEMA_VERSION);
        UUID requestId = UUID.fromString(matching(doc, "request_id", REQUEST_ID));
        Instant createdAt = Instant.parse(matching(doc, "created_at", TIMESTAMP));
        String modelVersion = matching(doc, "model_version", MODEL_VERSION);
        String schemaVersion = matching(doc, "feature_schema_version", FEATURE_SCHEMA_VERSION);
        String textSha256 = matching(doc, "text_sha256", SHA256);
        int charCount = integer(doc, "char_count", 1);
        int processingMs = integer(doc, "processing_ms", 0);
        boolean coldStart = bool(doc, "cold_start");
        String errorCode = doc.get("error_code").isNull() ? null : matching(doc, "error_code", ERROR_CODE);
        Integer tokenCount = doc.get("token_count").isNull() ? null : integer(doc, "token_count", 0);
        if ((tokenCount == null) != TEXT_TOO_LONG.equals(errorCode)) {
            throw new InvalidMessageException("token_count jest null wtedy i tylko wtedy, gdy error_code = TEXT_TOO_LONG");
        }

        List<String> names = featureNames.apply(schemaVersion).orElseThrow(
                () -> new InvalidMessageException("nieznana wersja schematu cech " + schemaVersion));
        List<String> ood = featureList(doc, "ood_features", names);
        List<String> top = featureList(doc, "top_features", names);
        if (top.size() > MAX_TOP_FEATURES) {
            throw new InvalidMessageException("top_features ma więcej niż " + MAX_TOP_FEATURES + " cech");
        }

        if (errorCode != null) {
            for (String field : RESULT_FIELDS) {
                if (!doc.get(field).isNull()) {
                    throw new InvalidMessageException("odrzucenie z polem wyniku " + field);
                }
            }
            if (!ood.isEmpty() || !top.isEmpty()) {
                throw new InvalidMessageException("odrzucenie z listą cech");
            }
            return new InferenceLogMessage(createdAt, requestId, modelVersion, schemaVersion, textSha256, charCount,
                    tokenCount, errorCode, null, null, null, null, List.of(), List.of(), null, null, null, coldStart,
                    processingMs);
        }

        for (String field : RESULT_FIELDS) {
            if (doc.get(field).isNull()) {
                throw new InvalidMessageException("ocena bez pola wyniku " + field);
            }
        }
        if (top.isEmpty()) {
            throw new InvalidMessageException("ocena bez top_features");
        }
        double probability = number(doc, "ai_probability");
        if (probability < 0 || probability > 1) {
            throw new InvalidMessageException("ai_probability poza [0, 1]");
        }
        String category = doc.get("category").isString() ? doc.get("category").asString() : null;
        if (!CATEGORIES.contains(category)) {
            throw new InvalidMessageException("nieznana kategoria");
        }
        List<Double> features = vector(doc, names.size());
        return new InferenceLogMessage(createdAt, requestId, modelVersion, schemaVersion, textSha256, charCount,
                tokenCount, null, probability, number(doc, "logit"), category, bool(doc, "out_of_distribution"), ood,
                top, features, integer(doc, "window_count", 1), bool(doc, "mixed_content_flag"), coldStart,
                processingMs);
    }

    private static String matching(JsonNode doc, String field, Pattern pattern) {
        JsonNode node = doc.get(field);
        if (!node.isString() || !pattern.matcher(node.asString()).matches()) {
            throw new InvalidMessageException(field + " niezgodne ze wzorcem kontraktu");
        }
        return node.asString();
    }

    private static int integer(JsonNode doc, String field, int min) {
        JsonNode node = doc.get(field);
        if (!node.isIntegralNumber() || !node.canConvertToInt() || node.intValue() < min) {
            throw new InvalidMessageException(field + " musi być liczbą całkowitą ≥ " + min);
        }
        return node.intValue();
    }

    private static double number(JsonNode doc, String field) {
        JsonNode node = doc.get(field);
        if (!node.isNumber() || !Double.isFinite(node.doubleValue())) {
            throw new InvalidMessageException(field + " musi być liczbą skończoną");
        }
        return node.doubleValue();
    }

    private static boolean bool(JsonNode doc, String field) {
        JsonNode node = doc.get(field);
        if (!node.isBoolean()) {
            throw new InvalidMessageException(field + " musi być wartością logiczną");
        }
        return node.booleanValue();
    }

    private static List<String> featureList(JsonNode doc, String field, List<String> names) {
        JsonNode node = doc.get(field);
        if (!node.isArray()) {
            throw new InvalidMessageException(field + " musi być listą");
        }
        List<String> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode item : node.values()) {
            if (!item.isString() || !names.contains(item.asString())) {
                throw new InvalidMessageException(field + " zawiera nazwę spoza schematu cech");
            }
            if (!seen.add(item.asString())) {
                throw new InvalidMessageException(field + " zawiera powtórzoną cechę");
            }
            result.add(item.asString());
        }
        return result;
    }

    private static List<Double> vector(JsonNode doc, int expected) {
        JsonNode node = doc.get("features");
        if (!node.isArray() || node.size() != expected) {
            throw new InvalidMessageException("features musi mieć " + expected + " wartości");
        }
        List<Double> result = new ArrayList<>(expected);
        for (JsonNode item : node.values()) {
            if (!item.isNumber() || !Double.isFinite(item.doubleValue())) {
                throw new InvalidMessageException("features zawiera wartość nieliczbową albo nieskończoną");
            }
            result.add(item.doubleValue());
        }
        return result;
    }
}
