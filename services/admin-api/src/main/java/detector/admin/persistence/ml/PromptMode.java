package detector.admin.persistence.ml;

import detector.admin.persistence.LowercaseEnumConverter;

/** Wartości w bazie małymi literami (CHECK w migracjach V2–V7). */
public enum PromptMode {
    CONTINUATION, PARAPHRASE;

    /** Konwerter JPA: {@code @Convert(converter = PromptMode.Converter.class)}. */
    public static final class Converter extends LowercaseEnumConverter<PromptMode> {
        public Converter() {
            super(PromptMode.class);
        }
    }
}
