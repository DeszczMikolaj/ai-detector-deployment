package detector.admin.persistence.core;

import detector.admin.persistence.LowercaseEnumConverter;

/** Wartości w bazie małymi literami (CHECK w migracjach V2–V7). */
public enum SampleLabel {
    HUMAN, AI;

    /** Konwerter JPA: {@code @Convert(converter = SampleLabel.Converter.class)}. */
    public static final class Converter extends LowercaseEnumConverter<SampleLabel> {
        public Converter() {
            super(SampleLabel.class);
        }
    }
}
