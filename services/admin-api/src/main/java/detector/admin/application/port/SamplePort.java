package detector.admin.application.port;

import detector.admin.application.view.BulkResult;
import detector.admin.application.view.ImportReport;
import detector.admin.application.view.PageOf;
import detector.admin.application.view.SampleDetail;
import detector.admin.application.view.SampleRow;
import java.util.List;
import java.util.Set;

/** Próbki ludzkie: kolejka, szczegóły, dodawanie, import i decyzje administratora (A3, A4). */
public interface SamplePort {

    /** Dozwolone pola sortowania kolejki. */
    Set<String> SORT_FIELDS = Set.of("createdAt", "id", "tokenCount");

    /** Strona kolejki; sortowanie spoza {@link #SORT_FIELDS} → {@link ValidationException}. */
    PageOf<SampleRow> page(SampleFilter filter, Pageable pageable);

    /** @throws NotFoundException brak próbki */
    SampleDetail detail(long id);

    /**
     * Dodaje próbkę ze statusem {@code PENDING}.
     *
     * @return identyfikator nowej próbki
     * @throws ValidationException duplikat tekstu ({@code text:DUPLICATE} z linkiem do istniejącej próbki)
     */
    long add(NewSample sample);

    /**
     * Importuje plik (do {@value Upload#MAX_RECORDS} rekordów); duplikaty i błędne rekordy trafiają do raportu, nie
     * przerywają importu.
     *
     * @throws ValidationException plik nieczytelny ({@code file:UNREADABLE}) albo za dużo rekordów
     *                             ({@code file:TOO_MANY_RECORDS})
     */
    ImportReport importFile(Upload file);

    /**
     * @throws NotFoundException brak próbki
     * @throws ConflictException próbka nie jest {@code PENDING} ({@link ConflictException#INVALID_STATE})
     */
    void approve(long id);

    /**
     * @throws NotFoundException brak próbki
     * @throws ConflictException próbka nie jest {@code PENDING} ({@link ConflictException#INVALID_STATE})
     */
    void reject(long id, RejectDecision decision);

    /**
     * Akcja na 1–{@value BulkAction#MAX_IDS} próbkach; próbki, których nie dotyczy, trafiają do
     * {@link BulkResult#failed()}.
     *
     * @throws ValidationException pusta lista albo więcej niż {@value BulkAction#MAX_IDS} identyfikatorów
     */
    BulkResult bulk(BulkAction action, List<Long> ids);
}
