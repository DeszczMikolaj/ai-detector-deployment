package detector.admin.application.port;

import java.time.LocalDate;

/**
 * Filtr dziennika audytu; {@code null} w polu = bez filtra. Zakres dat obustronnie domknięty.
 *
 * @param actor  login administratora
 * @param action kod akcji, np. {@code SAMPLE_APPROVED}
 */
public record AuditFilter(String actor, String action, LocalDate from, LocalDate to) {

    public AuditFilter {
        actor = actor == null || actor.isBlank() ? null : actor.strip();
        action = action == null || action.isBlank() ? null : action.strip();
        if (from != null && to != null && from.isAfter(to)) {
            throw ValidationException.of("to", "BEFORE_FROM");
        }
    }

    public static AuditFilter all() {
        return new AuditFilter(null, null, null, null);
    }
}
