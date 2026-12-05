package detector.admin.persistence.core;

import detector.admin.persistence.LowercaseEnumConverter;

/** Wartości w bazie małymi literami (CHECK w migracjach V2–V7). */
public enum SampleStatus {
    PENDING, VALIDATED, REJECTED;

    /** Konwerter JPA: {@code @Convert(converter = SampleStatus.Converter.class)}. */
    public static final class Converter extends LowercaseEnumConverter<SampleStatus> {
        public Converter() {
            super(SampleStatus.class);
        }
    }
}
