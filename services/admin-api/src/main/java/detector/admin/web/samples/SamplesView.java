package detector.admin.web.samples;

import detector.admin.application.view.BulkResult;
import detector.admin.application.view.PageOf;
import detector.admin.application.view.SampleRow;
import java.util.List;
import java.util.Map;

/**
 * Kolejka próbek: filtr tak, jak przyszedł w URL (do ponownego wypełnienia), błędy filtra, strona wyników
 * ({@code null} przy błędnym filtrze), adresy sąsiednich stron i wynik ostatniej akcji zbiorczej.
 *
 * @param bulk        wynik akcji zbiorczej albo {@code null}
 * @param bulkMessage komunikat o akcji zbiorczej (podsumowanie albo błąd) albo {@code null}
 * @param bulkForm    formularz akcji zbiorczej; po błędzie z zaznaczeniem i polami z żądania
 */
public record SamplesView(String status, String type, String domain, String sort, Map<String, String> errors,
                          PageOf<SampleRow> page, String previousHref, String nextHref, BulkResult bulk,
                          String bulkMessage, BulkForm bulkForm) {

    /** Sortowania dostępne w formularzu: klucz w URL → sortowanie portu (biała lista {@code SamplePort}). */
    public static final Map<String, String> SORTS = Map.of(
            "newest", "createdAt,desc",
            "oldest", "createdAt,asc",
            "tokens", "tokenCount,desc");
    public static final List<String> SORT_KEYS = List.of("newest", "oldest", "tokens");

    public SamplesView {
        errors = Map.copyOf(errors);
    }

    public String error(String field) {
        return errors.get(field);
    }

    SamplesView withBulk(BulkResult result, String message, BulkForm form) {
        return new SamplesView(status, type, domain, sort, errors, page, previousHref, nextHref, result, message,
                form);
    }
}
