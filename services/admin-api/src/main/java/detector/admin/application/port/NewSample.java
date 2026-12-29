package detector.admin.application.port;

import detector.admin.application.text.TextNormalizationException;
import detector.admin.application.text.TextNormalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Nowa próbka ludzka dodana ręcznie (A3). Typu nie ma: ręcznie dodaje się tylko próbki {@code HUMAN} (próbki AI
 * tworzy pipeline — CHECK {@code sample_ai_channel} w schemacie R02). {@link #toString()} pomija tekst.
 *
 * @param text      tekst próbki po normalizacji według reguły v1 ({@code contracts/text/normalization.v1.md}),
 *                  1–{@value #MAX_TEXT_CHARS} punktów kodowych (limit jak w kontrakcie oceny); nie {@code strip()},
 *                  bo obcina inne znaki niż reguła i hash w Javie różniłby się od hasha w Pythonie
 * @param domain    kod domeny ({@code ^[a-z][a-z0-9_]*$}) albo {@code null}
 * @param license   deklarowana licencja albo {@code null} (brak daje ostrzeżenie {@code LICENSE_DECLARED})
 * @param sourceRef skąd pochodzi tekst (opis lub URL) albo {@code null}
 * @param note      notatka administratora albo {@code null}
 */
public record NewSample(String text, String domain, String license, String sourceRef, String note) {

    public static final int MAX_TEXT_CHARS = 20_000;
    public static final int MAX_FIELD_CHARS = 500;
    private static final Pattern DOMAIN = Pattern.compile("[a-z][a-z0-9_]*");

    public NewSample {
        List<ValidationException.Violation> violations = new ArrayList<>();
        String normalized = null;
        try {
            normalized = TextNormalizer.normalize(text);
        } catch (TextNormalizationException e) {
            String code = e.code() == TextNormalizationException.Code.UNPAIRED_SURROGATE ? "ENCODING" : "REQUIRED";
            violations.add(new ValidationException.Violation("text", code, null));
        }
        text = normalized == null ? "" : normalized;
        domain = blankToNull(domain);
        license = blankToNull(license);
        sourceRef = blankToNull(sourceRef);
        note = blankToNull(note);
        if (text.indexOf('\0') >= 0) {
            // PostgreSQL nie przechowuje U+0000 w polach tekstowych.
            violations.add(new ValidationException.Violation("text", "ENCODING", null));
        }
        if (normalized != null && text.codePointCount(0, text.length()) > MAX_TEXT_CHARS) {
            violations.add(new ValidationException.Violation("text", "TOO_LONG", null));
        }
        if (domain != null && !DOMAIN.matcher(domain).matches()) {
            violations.add(new ValidationException.Violation("domain", "INVALID", null));
        }
        checkText(violations, "license", license);
        checkText(violations, "sourceRef", sourceRef);
        checkText(violations, "note", note);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }

    @Override
    public String toString() {
        return "NewSample[chars=" + text.length() + ", domain=" + domain + "]";
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static void checkText(List<ValidationException.Violation> violations, String field, String value) {
        if (value != null && value.indexOf('\0') >= 0) {
            violations.add(new ValidationException.Violation(field, "ENCODING", null));
        }
        if (value != null && value.length() > MAX_FIELD_CHARS) {
            violations.add(new ValidationException.Violation(field, "TOO_LONG", null));
        }
    }
}
