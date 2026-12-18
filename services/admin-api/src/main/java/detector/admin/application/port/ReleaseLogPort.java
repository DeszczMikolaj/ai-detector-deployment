package detector.admin.application.port;

import detector.admin.application.view.InferenceReleaseRow;
import detector.admin.application.view.ReleaseKind;
import java.util.List;
import java.util.Optional;

/**
 * Historia wydań usługi oceny ({@code ml.inference_release}, #57) z wpisami w dzienniku audytu. Najwyżej jedno wydanie
 * w stanie RUNNING — pilnuje tego unikalny indeks w bazie.
 */
public interface ReleaseLogPort {

    /**
     * Zakłada wydanie w stanie RUNNING jako bieżący aktor.
     *
     * @return identyfikator wydania
     * @throws ConflictException ({@link ConflictException#INVALID_STATE}) trwa inne wydanie
     */
    long start(ReleaseKind kind, String imageTag);

    /** Wydanie zakończone przełączeniem aliasu z {@code fromVersion} na {@code toVersion}. */
    void succeed(long id, String fromVersion, String toVersion);

    /** Wydanie przerwane; alias {@code champion} bez zmian. */
    void fail(long id, String error);

    /**
     * Wydania RUNNING bez wykonawcy (restart admin-api w trakcie) → FAILED.
     *
     * @return liczba zamkniętych wydań
     */
    int abandonRunning(String error);

    /** Opis trwającego wydania (blokuje wieczorne zatrzymanie instancji) albo pusty. */
    Optional<String> running();

    /** Ostatnie wydania, od najnowszego. */
    List<InferenceReleaseRow> recent(int limit);
}
