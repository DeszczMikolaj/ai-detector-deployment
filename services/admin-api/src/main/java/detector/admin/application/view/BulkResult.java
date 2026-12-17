package detector.admin.application.view;

import java.util.List;

/** Wynik akcji zbiorczej na próbkach: które się udały, które nie i dlaczego (kod z katalogu komunikatów). */
public record BulkResult(List<Long> succeeded, List<Failure> failed) {

    public BulkResult {
        succeeded = List.copyOf(succeeded);
        failed = List.copyOf(failed);
    }

    /** Próbka, której akcja nie dotyczyła, np. {@code NOT_PENDING} albo {@code NOT_FOUND}. */
    public record Failure(long id, String code) {
    }
}
