package detector.admin.application.text;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Tekst znormalizowany z wartościami pochodnymi (reguła v1, „Pochodne wartości”): {@code text_sha256} to SHA-256
 * bajtów UTF-8, a {@code char_count} — liczba punktów kodowych, czyli {@code len()} w Pythonie.
 *
 * @param text       tekst po {@link TextNormalizer#normalize(String)}
 * @param sha256     64 znaki szesnastkowe małymi literami ({@code core.sample_text.text_sha256})
 * @param charCount  liczba punktów kodowych ({@code core.sample_text.char_count})
 */
public record NormalizedText(String text, String sha256, int charCount) {

    public NormalizedText {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(sha256, "sha256");
    }

    /**
     * Normalizuje tekst i liczy wartości pochodne.
     *
     * @throws TextNormalizationException tekstu nie da się znormalizować
     */
    public static NormalizedText of(String raw) {
        String text = TextNormalizer.normalize(raw);
        return new NormalizedText(text, sha256Hex(text), text.codePointCount(0, text.length()));
    }

    /** SHA-256 bajtów UTF-8 tekstu już znormalizowanego, szesnastkowo małymi literami. */
    public static String sha256Hex(String normalized) {
        return HexFormat.of().formatHex(sha256(normalized.getBytes(StandardCharsets.UTF_8)));
    }

    static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 jest wymagany w każdej implementacji JDK", e);
        }
    }

    /** Bez treści tekstu (ADR-0006): tylko hash i długość. */
    @Override
    public String toString() {
        return "NormalizedText[sha256=" + sha256 + ", chars=" + charCount + "]";
    }
}
