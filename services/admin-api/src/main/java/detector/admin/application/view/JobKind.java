package detector.admin.application.view;

/** Rodzaj joba AWS Batch — etap pipeline. */
public enum JobKind {
    VALIDATE,
    GENERATE,
    EXTRACT,
    TRAIN,
    EVALUATE
}
