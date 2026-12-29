package detector.admin.web.audit;

import detector.admin.application.view.AuditEntry;
import detector.admin.application.view.PageOf;
import java.util.Map;

/**
 * Widok dziennika audytu: wartości filtra tak, jak je wpisano (do ponownego wypełnienia formularza), błędy pól
 * (pole → gotowy komunikat), strona wyników ({@code null}, gdy filtr ma błędy) i adresy sąsiednich stron.
 */
public record AuditView(String actor, String action, String from, String to, Map<String, String> errors,
                        PageOf<AuditEntry> page, String previousHref, String nextHref) {

    public AuditView {
        errors = Map.copyOf(errors);
    }

    public String error(String field) {
        return errors.get(field);
    }

    public boolean hasErrors() {
        return !errors.isEmpty();
    }
}
