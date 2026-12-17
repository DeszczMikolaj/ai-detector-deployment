package detector.admin.persistence.ml;

/** Stan joba AWS Batch (ADR-0013). */
public enum BatchState {
    SUBMITTED, PENDING, RUNNABLE, STARTING, RUNNING, SUCCEEDED, FAILED
}
