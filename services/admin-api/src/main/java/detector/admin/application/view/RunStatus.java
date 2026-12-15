package detector.admin.application.view;

/**
 * Status uruchomienia douczania ({@code ml.pipeline_run.status}, schemat R02). Ostatnie cztery wartości są końcowe:
 * po nich panel kończy polling (HTTP 286).
 */
public enum RunStatus {
    QUEUED,
    VALIDATING,
    GENERATING,
    EXTRACTING,
    TRAINING,
    EVALUATING,
    AWAITING_DECISION,
    PROMOTING,
    PROMOTED,
    REJECTED,
    FAILED,
    CANCELLED;

    /** {@code true} dla statusu, po którym uruchomienie już się nie zmienia. */
    public boolean terminal() {
        return this == PROMOTED || this == REJECTED || this == FAILED || this == CANCELLED;
    }

    /** {@code true}, dopóki uruchomienie blokuje start następnego (wszystko poza statusami końcowymi). */
    public boolean active() {
        return !terminal();
    }
}
