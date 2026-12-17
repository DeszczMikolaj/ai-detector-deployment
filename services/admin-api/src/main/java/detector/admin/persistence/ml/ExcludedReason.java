package detector.admin.persistence.ml;

/** Powód wyłączenia próbki z wejścia uruchomienia (ml.pipeline_run_input). */
public enum ExcludedReason {
    TOKEN_RANGE, LANGUAGE_PL, ENCODING, NO_AI_SAMPLE
}
