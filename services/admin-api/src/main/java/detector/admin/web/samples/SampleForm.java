package detector.admin.web.samples;

import java.util.Map;

/**
 * Formularz próbki (dodanie, odrzucenie): wartości do ponownego wypełnienia, błędy pól (pole → komunikat), link do
 * istniejącej próbki przy duplikacie i komunikat dla całego formularza. Wartości trafiają tylko do treści
 * odpowiedzi ({@code no-store}) — nigdy do URL ani logów.
 */
public record SampleForm(Map<String, String> values, Map<String, String> errors, String duplicateHref,
                         String formError) {

    public static final SampleForm EMPTY = new SampleForm(Map.of(), Map.of(), null, null);

    public SampleForm {
        values = Map.copyOf(values);
        errors = Map.copyOf(errors);
    }

    public String value(String field) {
        return values.getOrDefault(field, "");
    }

    public String error(String field) {
        return errors.get(field);
    }
}
