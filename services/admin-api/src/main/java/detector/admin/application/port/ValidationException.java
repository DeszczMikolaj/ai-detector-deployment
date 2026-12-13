package detector.admin.application.port;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Niepoprawne dane polecenia — web-errors odpowiada 422 i pokazuje błędy przy polach. Komunikat wyjątku zawiera
 * tylko pola i kody, nigdy wartości (w polu może być tekst próbki).
 */
public class ValidationException extends RuntimeException {

    private final transient List<Violation> violations;

    public ValidationException(List<Violation> violations) {
        super(describe(violations));
        this.violations = List.copyOf(violations);
        if (this.violations.isEmpty()) {
            throw new IllegalArgumentException("ValidationException wymaga co najmniej jednego naruszenia");
        }
    }

    /** Jedno naruszenie bez linku. */
    public static ValidationException of(String field, String code) {
        return new ValidationException(List.of(new Violation(field, code, null)));
    }

    /** Jedno naruszenie z linkiem, np. do istniejącej próbki przy duplikacie. */
    public static ValidationException withLink(String field, String code, String href) {
        return new ValidationException(List.of(new Violation(field, code, Objects.requireNonNull(href, "href"))));
    }

    public List<Violation> violations() {
        return violations;
    }

    private static String describe(List<Violation> violations) {
        return violations.stream().map(v -> v.field() + ":" + v.code()).collect(Collectors.joining(", "));
    }

    /**
     * Naruszenie reguły pola.
     *
     * @param field nazwa pola formularza (np. {@code text}, {@code file}, {@code confirmVersion})
     * @param code  kod komunikatu w katalogu, np. {@code DUPLICATE}, {@code REQUIRED}, {@code TOO_LONG}
     * @param href  link pomocniczy albo {@code null}
     */
    public record Violation(String field, String code, String href) {

        public Violation {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(code, "code");
        }
    }
}
