package detector.admin.persistence.core;

/** Powód odrzucenia próbki (core.sample.rejection_reason). */
public enum RejectionReason {
    DUPLICATE, NOT_POLISH, LOOKS_AI, LOW_QUALITY, LICENSE, TOKEN_RANGE, ENCODING, OTHER
}
