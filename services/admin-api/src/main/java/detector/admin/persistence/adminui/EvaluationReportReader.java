package detector.admin.persistence.adminui;

import detector.admin.application.port.EvaluationReportPort.ReportDetails;
import detector.admin.application.view.CalibrationBin;
import detector.admin.application.view.ConfusionMatrix;
import detector.admin.application.view.GlobalImportance;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Odczyt sekcji panelu z raportu {@code evaluation-report.v1} (contracts/pipeline). Tolerant reader (D11): nieznane
 * pola są pomijane, a brak pola wymaganego przez schemat albo zła wersja schematu kończy się
 * {@link IllegalArgumentException}. Zgodność z fiksturami kontraktu sprawdza test.
 */
final class EvaluationReportReader {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private EvaluationReportReader() {
    }

    /** @param modelVersion challenger, dla którego raport został odczytany — musi się zgadzać z raportem */
    static ReportDetails read(byte[] content, String modelVersion) {
        JsonNode root = JSON.readTree(content);
        String schema = text(root, "schema_version");
        if (!schema.startsWith("1.")) {
            throw new IllegalArgumentException("Nieobsługiwana wersja raportu: " + schema);
        }
        String challenger = text(required(root, "challenger"), "model_version");
        if (!challenger.equals(modelVersion)) {
            throw new IllegalArgumentException("Raport dotyczy " + challenger + ", a nie " + modelVersion);
        }
        JsonNode calibration = required(root, "calibration");
        JsonNode champion = calibration.path("champion");
        return new ReportDetails(champion.isObject() ? bins(champion) : List.of(),
                bins(required(calibration, "challenger")), confusion(required(root, "confusion")),
                importance(required(root, "importance")));
    }

    private static List<CalibrationBin> bins(JsonNode calibration) {
        List<CalibrationBin> bins = new ArrayList<>();
        for (JsonNode bin : array(calibration, "bins")) {
            bins.add(new CalibrationBin(number(bin, "from"), number(bin, "to"), nullable(bin, "mean_predicted"),
                    nullable(bin, "observed_rate"), integer(bin, "n")));
        }
        return bins;
    }

    private static List<ConfusionMatrix> confusion(JsonNode matrices) {
        List<ConfusionMatrix> result = new ArrayList<>();
        for (JsonNode m : elements(matrices)) {
            result.add(new ConfusionMatrix(text(m, "model_version"), number(m, "threshold"), integer(m, "tn"),
                    integer(m, "fp"), integer(m, "fn"), integer(m, "tp")));
        }
        return result;
    }

    /** Etykiety cech dokłada widok z katalogu komunikatów, dlatego {@code labelPl} jest puste. */
    private static List<GlobalImportance> importance(JsonNode features) {
        List<GlobalImportance> result = new ArrayList<>();
        for (JsonNode f : elements(features)) {
            JsonNode rankChampion = f.path("rank_champion");
            result.add(new GlobalImportance(text(f, "feature"), null, nullable(f, "mean_abs_shap_champion"),
                    number(f, "mean_abs_shap_challenger"), rankChampion.isNumber() ? rankChampion.asInt() : 0,
                    integer(f, "rank_challenger")));
        }
        return result;
    }

    private static JsonNode required(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            throw new IllegalArgumentException("Brak pola " + field);
        }
        return value;
    }

    private static List<JsonNode> array(JsonNode node, String field) {
        return elements(required(node, field));
    }

    private static List<JsonNode> elements(JsonNode node) {
        if (!node.isArray()) {
            throw new IllegalArgumentException("Oczekiwana tablica");
        }
        List<JsonNode> list = new ArrayList<>();
        node.forEach(list::add);
        return list;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = required(node, field);
        if (!value.isString()) {
            throw new IllegalArgumentException("Pole " + field + " nie jest tekstem");
        }
        return value.asString();
    }

    private static double number(JsonNode node, String field) {
        JsonNode value = required(node, field);
        if (!value.isNumber()) {
            throw new IllegalArgumentException("Pole " + field + " nie jest liczbą");
        }
        return value.asDouble();
    }

    private static int integer(JsonNode node, String field) {
        JsonNode value = required(node, field);
        if (!value.isIntegralNumber()) {
            throw new IllegalArgumentException("Pole " + field + " nie jest liczbą całkowitą");
        }
        return value.asInt();
    }

    /** Pusty kubełek kalibracji i brak championa: {@code null} → NaN (widok pokazuje „—”). */
    private static double nullable(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isNumber() ? value.asDouble() : Double.NaN;
    }
}
