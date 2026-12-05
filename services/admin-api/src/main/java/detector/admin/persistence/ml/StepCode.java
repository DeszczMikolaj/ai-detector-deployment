package detector.admin.persistence.ml;

/** Etap uruchomienia; bez DECIDE także rodzaj joba Batch (JobKind). */
public enum StepCode {
    VALIDATE, GENERATE, EXTRACT, TRAIN, EVALUATE, DECIDE
}
