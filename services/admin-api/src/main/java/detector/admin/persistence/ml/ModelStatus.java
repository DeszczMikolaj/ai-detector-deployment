package detector.admin.persistence.ml;

import detector.admin.persistence.LowercaseEnumConverter;

/** Wartości w bazie małymi literami (CHECK w migracjach V2–V7). */
public enum ModelStatus {
    CHALLENGER, CHAMPION, ARCHIVED, REJECTED;

    /** Konwerter JPA: {@code @Convert(converter = ModelStatus.Converter.class)}. */
    public static final class Converter extends LowercaseEnumConverter<ModelStatus> {
        public Converter() {
            super(ModelStatus.class);
        }
    }
}
