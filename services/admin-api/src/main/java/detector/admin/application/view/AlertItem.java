package detector.admin.application.view;

import java.time.OffsetDateTime;
import java.util.Objects;

/** Alert na przeglądzie; {@code message} to tekst gotowy do wyświetlenia, {@code href} — opcjonalny link do szczegółów. */
public record AlertItem(Severity severity, String code, String message, OffsetDateTime since, String href) {

    public AlertItem {
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(code, "code");
    }
}
