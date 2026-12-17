package detector.admin.persistence.ml;

import detector.admin.persistence.LowercaseEnumConverter;

/** Wartości w bazie małymi literami (CHECK w migracjach V2–V7). */
public enum PromotionKind {
    PROMOTE, ROLLBACK, IMPORT;

    /** Konwerter JPA: {@code @Convert(converter = PromotionKind.Converter.class)}. */
    public static final class Converter extends LowercaseEnumConverter<PromotionKind> {
        public Converter() {
            super(PromotionKind.class);
        }
    }
}
