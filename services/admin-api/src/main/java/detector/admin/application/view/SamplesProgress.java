package detector.admin.application.view;

/**
 * Postęp zbierania próbek ludzkich na przeglądzie.
 *
 * @param validatedUnused zatwierdzone próbki, których nie użył jeszcze żaden trening
 * @param requiredN       minimalna liczba próbek do startu uruchomienia (ustawienie panelu)
 * @param pendingReview   próbki czekające na decyzję administratora
 */
public record SamplesProgress(int validatedUnused, int requiredN, int pendingReview) {

    /** {@code true}, gdy zebrano dość próbek do startu uruchomienia. */
    public boolean enough() {
        return validatedUnused >= requiredN;
    }
}
