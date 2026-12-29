package detector.admin.web.samples;

import java.util.List;
import java.util.Map;

/**
 * Formularz akcji zbiorczej po błędzie: zaznaczenie i pola wracają tak, jak je wysłano. Bez tego akcja wracała na
 * „zatwierdź” z pustym zaznaczeniem, więc łatwo było zatwierdzić próbki zamiast je odrzucić.
 *
 * @param errors pole ({@code ids}, {@code action}, {@code reason}, {@code comment}) → gotowy komunikat
 */
public record BulkForm(List<String> ids, String action, String reason, String comment, Map<String, String> errors) {

    static final BulkForm EMPTY = new BulkForm(List.of(), null, null, null, Map.of());

    public BulkForm {
        ids = ids == null ? List.of() : List.copyOf(ids);
        errors = Map.copyOf(errors);
    }

    public boolean selected(long id) {
        return ids.contains(Long.toString(id));
    }

    public String error(String field) {
        return errors.get(field);
    }
}
