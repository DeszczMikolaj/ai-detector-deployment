package detector.admin.web.runs;

import detector.admin.application.view.NewRunForm;
import java.util.Map;

/**
 * Stan formularza nowego uruchomienia: klucz idempotencji (z portu przy pierwszym wyświetleniu, ten sam po błędzie),
 * wybrane wartości, błędy pól i komunikat dla całego formularza (konflikt).
 */
public record RunFormState(String idempotencyKey, Map<String, String> values, Map<String, String> errors,
                           String formError) {

    public RunFormState {
        values = Map.copyOf(values);
        errors = Map.copyOf(errors);
    }

    static RunFormState fresh(NewRunForm form) {
        return new RunFormState(form.idempotencyKey(), Map.of("queue", "SPOT"), Map.of(), null);
    }

    public String value(String field) {
        return values.getOrDefault(field, "");
    }

    public String error(String field) {
        return errors.get(field);
    }
}
