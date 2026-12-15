package detector.admin.application.view;

import java.time.OffsetDateTime;
import java.util.Objects;

/** Wpis dziennika audytu; {@code details} bez treści próbek i tekstów klientów. */
public record AuditEntry(OffsetDateTime at, String actor, String action, String target, String details) {

    public AuditEntry {
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(action, "action");
    }
}
