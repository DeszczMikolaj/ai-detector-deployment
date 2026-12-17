package detector.admin.application.view;

/** Krok uruchomienia douczania widoczny w panelu; {@code DECIDE} to decyzja administratora po raporcie. */
public enum StepCode {
    VALIDATE,
    GENERATE,
    EXTRACT,
    TRAIN,
    EVALUATE,
    DECIDE
}
