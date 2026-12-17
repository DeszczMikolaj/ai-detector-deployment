package detector.admin.persistence.ml;

import detector.admin.persistence.LowercaseEnumConverter;

/** Wartości w bazie małymi literami (CHECK w migracjach V2–V7). */
public enum QueueKind {
    SPOT, ONDEMAND;

    /** Konwerter JPA: {@code @Convert(converter = QueueKind.Converter.class)}. */
    public static final class Converter extends LowercaseEnumConverter<QueueKind> {
        public Converter() {
            super(QueueKind.class);
        }
    }
}
