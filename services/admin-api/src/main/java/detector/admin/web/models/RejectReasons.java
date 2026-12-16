package detector.admin.web.models;

import detector.admin.application.port.ValidationException;
import detector.admin.application.port.ValidationException.Violation;
import detector.admin.web.ui.Texts;
import java.util.ArrayList;
import java.util.List;

/**
 * Powód odrzucenia challengera: lista w UI składana do jednego tekstu (decyzja z 16.12). Port i schemat R02
 * ({@code ml.model_registry.rejected_reason}) przyjmują wolny tekst — lista porządkuje tylko formularz.
 * Wynik: „Etykieta powodu” albo „Etykieta powodu: opis”, najwyżej {@value #MAX_LENGTH} znaków.
 */
public final class RejectReasons {

    static final List<String> CODES = List.of("WORSE_SLICE", "CALIBRATION", "DATA_QUALITY", "FEATURE_SCHEMA", "OTHER");
    static final String OTHER = "OTHER";
    static final int MAX_LENGTH = 500;
    /** Limit opisu (pole formularza i serwer); etykieta + „: ” + opis mieści się w {@value #MAX_LENGTH}. */
    public static final int DESCRIPTION_MAX_LENGTH = 400;

    private RejectReasons() {
    }

    /** Kody powodów w kolejności listy w formularzu; etykiety w katalogu komunikatów ({@code reject.reason.<KOD>}). */
    public static List<String> codes() {
        return CODES;
    }

    /** Tekst powodu dla portu; błędy pól {@code reasonCode} i {@code description} jako {@link ValidationException}. */
    static String compose(String code, String description, Texts texts) {
        List<Violation> violations = new ArrayList<>();
        String detail = description == null ? "" : description.strip();
        if (code == null || code.isBlank()) {
            violations.add(new Violation("reasonCode", "REQUIRED", null));
        } else if (!CODES.contains(code)) {
            violations.add(new Violation("reasonCode", "UNKNOWN", null));
        } else if (OTHER.equals(code) && detail.isEmpty()) {
            violations.add(new Violation("description", "REQUIRED", null));
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        if (detail.length() > DESCRIPTION_MAX_LENGTH) {
            throw ValidationException.of("description", "TOO_LONG");
        }
        String label = texts.get("reject.reason." + code);
        String text = detail.isEmpty() ? label : label + ": " + detail;
        if (text.length() > MAX_LENGTH) {
            // Etykiety mają kilkadziesiąt znaków (test katalogu), więc tu trafia tylko błąd w katalogu komunikatów.
            throw new IllegalStateException("Etykieta powodu " + code + " jest za długa");
        }
        return text;
    }
}
