package detector.admin.persistence.core;

import detector.admin.persistence.LowercaseEnumConverter;

/** Wartości w bazie małymi literami (CHECK w migracjach V2–V7). */
public enum CheckSource {
    AUTO, MANUAL;

    /** Konwerter JPA: {@code @Convert(converter = CheckSource.Converter.class)}. */
    public static final class Converter extends LowercaseEnumConverter<CheckSource> {
        public Converter() {
            super(CheckSource.class);
        }
    }
}
