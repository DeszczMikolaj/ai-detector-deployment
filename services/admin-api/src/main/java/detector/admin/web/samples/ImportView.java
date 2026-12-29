package detector.admin.web.samples;

import detector.admin.application.view.ImportReport;
import java.util.List;

/**
 * Import próbek: raport ({@code null} przed wysłaniem i przy błędzie pliku), komunikat błędu pliku i wiersze raportu
 * z gotowymi komunikatami. Raport nie zawiera tekstów — tylko numery rekordów, kody i numery istniejących próbek.
 */
public record ImportView(ImportReport report, String fileError, List<IssueRow> issues) {

    public static final ImportView EMPTY = new ImportView(null, null, List.of());

    public ImportView {
        issues = List.copyOf(issues);
    }

    /**
     * Odrzucony rekord do tabeli raportu.
     *
     * @param field        nazwa pola rekordu po polsku albo „cały rekord”, gdy wiersz nie jest obiektem JSON
     * @param existingHref link do istniejącej próbki (duplikat) albo {@code null}
     * @param testSet      duplikat próbki z aktualnego zbioru testowego
     */
    public record IssueRow(int record, String field, String code, String message, String existingHref, boolean testSet) {
    }
}
