package detector.admin.application.text;

/**
 * Tekstu nie da się znormalizować według reguły v1 ({@code contracts/text/normalization.v1.md}).
 * Komunikat nigdy nie zawiera tekstu (ADR-0006).
 */
public final class TextNormalizationException extends RuntimeException {

    /** Kody błędów z reguły normalizacji; te same w Pythonie ({@code detector_features.text}). */
    public enum Code {
        /** Osierocony surogat UTF-16, np. po ucięciu {@code String} w środku pary zastępczej. */
        UNPAIRED_SURROGATE,
        /** Tekst pusty po normalizacji (same znaki białe albo pusty). */
        EMPTY_AFTER_NORMALIZATION
    }

    private final Code code;

    TextNormalizationException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
