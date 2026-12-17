package detector.admin.persistence.ml;

/** Stan etapu uruchomienia (ml.pipeline_step.state). */
public enum StepState {
    PENDING, RUNNING, DONE, FAILED, SKIPPED
}
