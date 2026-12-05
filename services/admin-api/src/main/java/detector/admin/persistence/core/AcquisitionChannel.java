package detector.admin.persistence.core;

import detector.admin.persistence.LowercaseEnumConverter;

/** Wartości w bazie małymi literami (CHECK w migracjach V2–V7). */
public enum AcquisitionChannel {
    ADMIN_UPLOAD, ADMIN_BULK, PIPELINE, SEED_IMPORT;

    /** Konwerter JPA: {@code @Convert(converter = AcquisitionChannel.Converter.class)}. */
    public static final class Converter extends LowercaseEnumConverter<AcquisitionChannel> {
        public Converter() {
            super(AcquisitionChannel.class);
        }
    }
}
