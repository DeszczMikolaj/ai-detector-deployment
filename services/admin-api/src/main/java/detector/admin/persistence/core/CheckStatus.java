package detector.admin.persistence.core;

import detector.admin.persistence.LowercaseEnumConverter;

/** Wartości w bazie małymi literami (CHECK w migracjach V2–V7). */
public enum CheckStatus {
    PASSED, FAILED, WARNING, PENDING;

    /** Konwerter JPA: {@code @Convert(converter = CheckStatus.Converter.class)}. */
    public static final class Converter extends LowercaseEnumConverter<CheckStatus> {
        public Converter() {
            super(CheckStatus.class);
        }
    }
}
