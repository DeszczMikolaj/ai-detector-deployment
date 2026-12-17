package detector.admin.application.view;

import java.util.Objects;

/** Wynik jednego sprawdzenia próbki; {@code detail} — krótki opis bez treści próbki. */
public record CheckResult(CheckCode code, CheckStatus status, CheckSource source, String detail) {

    public CheckResult {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(source, "source");
    }
}
