package detector.admin.application.view;

import java.util.List;

/**
 * Wynik importu pliku próbek. Każdy rekord pliku jest albo przyjęty ({@code createdIds}), albo odrzucony
 * ({@code issues}, jeden wpis na rekord).
 *
 * @param records liczba rekordów w pliku
 */
public record ImportReport(String filename, int records, List<Long> createdIds, List<ImportIssue> issues) {

    public ImportReport {
        createdIds = List.copyOf(createdIds);
        issues = List.copyOf(issues);
        if (records != createdIds.size() + issues.size()) {
            throw new IllegalArgumentException("records musi być równe przyjętym + odrzuconym");
        }
    }

    /**
     * Odrzucony rekord pliku.
     *
     * @param record           numer rekordu od 1
     * @param field            pole rekordu, którego dotyczy błąd, np. {@code text} albo {@code domain};
     *                         {@code null}, gdy rekordu nie da się odczytać jako obiektu JSON
     * @param code             kod błędu (katalog komunikatów), np. {@code EXACT_DUPLICATE}
     * @param existingSampleId istniejąca próbka przy duplikacie albo {@code null}
     */
    public record ImportIssue(int record, String field, String code, Long existingSampleId) {
    }
}
