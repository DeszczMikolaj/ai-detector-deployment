package detector.admin.application.view;

/** Stan joba AWS Batch (bez {@code CANCELLED} — Batch go nie ma; przerwany job kończy się {@code FAILED}). */
public enum BatchState {
    SUBMITTED,
    PENDING,
    RUNNABLE,
    STARTING,
    RUNNING,
    SUCCEEDED,
    FAILED
}
