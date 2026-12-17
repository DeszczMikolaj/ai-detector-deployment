package detector.admin.persistence.ml;

import detector.admin.persistence.LowercaseEnumConverter;

/** Wartości w bazie małymi literami (CHECK w migracjach V2–V7). */
public enum EventSource {
    BATCH, WORKER;

    /** Konwerter JPA: {@code @Convert(converter = EventSource.Converter.class)}. */
    public static final class Converter extends LowercaseEnumConverter<EventSource> {
        public Converter() {
            super(EventSource.class);
        }
    }
}
