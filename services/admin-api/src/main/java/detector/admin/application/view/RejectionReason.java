package detector.admin.application.view;

/** Powód odrzucenia próbki ({@code core.sample.rejection_reason}, schemat R02); {@code OTHER} wymaga komentarza. */
public enum RejectionReason {
    DUPLICATE,
    NOT_POLISH,
    LOOKS_AI,
    LOW_QUALITY,
    LICENSE,
    TOKEN_RANGE,
    ENCODING,
    OTHER
}
