package detector.admin.application.port;

import detector.admin.application.view.BatchJobRow;
import detector.admin.application.view.NewRunForm;
import detector.admin.application.view.RunStatusView;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Uruchomienia douczania i joby AWS Batch (A5–A8). */
public interface RunPort {

    /** Formularz z warunkami startu, generatorami, szablonami, szacunkiem i nowym kluczem idempotencji. */
    NewRunForm newRunForm();

    /**
     * Startuje uruchomienie. Powtórzenie z tym samym kluczem i tymi samymi danymi zwraca ten sam identyfikator.
     *
     * @throws ConflictException trwa inne uruchomienie ({@link ConflictException#RUN_ACTIVE}) albo klucz użyty
     *                           z innymi danymi ({@link ConflictException#IDEMPOTENCY_KEY_REUSED})
     */
    long start(StartRun command, UUID idempotencyKey);

    /**
     * Stan uruchomienia, jeśli zmienił się od {@code sinceVersion}; {@code Optional.empty()} → kontroler odpowiada
     * 204. {@code sinceVersion = 0} zawsze zwraca stan.
     *
     * @throws NotFoundException brak uruchomienia
     */
    Optional<RunStatusView> status(long id, long sinceVersion);

    List<BatchJobRow> jobs(JobFilter filter);

    /**
     * @throws NotFoundException brak uruchomienia
     * @throws ConflictException uruchomienie już zakończone ({@link ConflictException#INVALID_STATE})
     */
    void cancel(long id);

    /**
     * Ponawia nieudane fragmenty (chunki) generacji.
     *
     * @throws NotFoundException brak uruchomienia
     * @throws ConflictException brak nieudanych fragmentów ({@link ConflictException#INVALID_STATE})
     */
    void retryFailedChunks(long id);
}
