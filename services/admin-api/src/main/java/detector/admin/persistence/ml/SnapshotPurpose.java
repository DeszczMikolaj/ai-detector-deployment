package detector.admin.persistence.ml;

import detector.admin.persistence.LowercaseEnumConverter;

/** Wartości w bazie małymi literami (CHECK w migracjach V2–V7). */
public enum SnapshotPurpose {
    TRAIN, TEST;

    /** Konwerter JPA: {@code @Convert(converter = SnapshotPurpose.Converter.class)}. */
    public static final class Converter extends LowercaseEnumConverter<SnapshotPurpose> {
        public Converter() {
            super(SnapshotPurpose.class);
        }
    }
}
