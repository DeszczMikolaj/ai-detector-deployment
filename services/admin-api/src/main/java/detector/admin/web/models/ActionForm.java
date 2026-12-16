package detector.admin.web.models;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Objects;

/**
 * Formularz akcji na modelu (A3 cz. 2): promocja, przywrócenie albo odrzucenie. Klucz idempotencji powstaje przy
 * renderze formularza i jedzie w ukrytym polu (nigdy w URL); po błędzie formularz wraca z tym samym kluczem.
 *
 * @param action           {@code promote}, {@code rollback} albo {@code reject}
 * @param expectedChampion champion widziany przy renderze (optymistyczna blokada promocji); {@code null} bez championa
 * @param values           wartości pól wpisane przez administratora (do ponownego wypełnienia)
 * @param errors           pole → gotowy komunikat
 * @param formError        komunikat dla całego formularza (konflikt stanu) albo {@code null}
 * @param championTo       przywracany model był championem do tej daty (ostrzeżenie o rozgrzewaniu)
 */
public record ActionForm(String action, String version, String expectedChampion, String idempotencyKey,
                         Map<String, String> values, Map<String, String> errors, String formError,
                         OffsetDateTime championTo) {

    public static final String PROMOTE = "promote";
    public static final String ROLLBACK = "rollback";
    public static final String REJECT = "reject";

    public ActionForm {
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        values = Map.copyOf(values);
        errors = Map.copyOf(errors);
    }

    public String value(String field) {
        return values.get(field);
    }

    public String error(String field) {
        return errors.get(field);
    }

    public String postUrl() {
        return ROLLBACK.equals(action) ? "/admin/models/rollback" : "/admin/models/" + version + "/" + action;
    }

    public String confirmUrl() {
        return ROLLBACK.equals(action) ? "/admin/models/rollback/confirm?target=" + version
                : "/admin/models/" + version + "/" + action + "/confirm";
    }

    public String formId() {
        return action + "-form";
    }

    public String dialogId() {
        return action + "-dialog";
    }

    ActionForm withErrors(Map<String, String> fieldErrors, String message, Map<String, String> typed) {
        return new ActionForm(action, version, expectedChampion, idempotencyKey, typed, fieldErrors, message,
                championTo);
    }
}
