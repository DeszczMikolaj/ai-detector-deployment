package detector.admin.application.text;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Kubełek podziału grupowego 0–99 (ADR-0026): {@code U64(SHA-256(UTF-8("split-v1:" + klucz_grupy))[0..8]) mod 100}.
 *
 * <p>Kluczem grupy jest {@code text_sha256} jej próbki ludzkiej; próbka AI dziedziczy klucz po próbce, z której
 * powstała. Kubełek liczymy raz, przy przyjęciu próbki, i nigdy go nie przeliczamy (U-27). Liczy go wyłącznie
 * aplikacja, bo PostgreSQL nie ma 64-bitowych liczb bez znaku.
 */
public final class SplitBucket {

    /** Sól i wersja zasady podziału; nowa wersja wzoru wymaga nowego ADR i nowej soli. */
    public static final String SALT = "split-v1";

    private static final Pattern GROUP_KEY = Pattern.compile("[0-9a-f]{64}");

    private SplitBucket() {
    }

    /**
     * @throws IllegalArgumentException {@code INVALID_GROUP_KEY}: klucz nie ma 64 znaków szesnastkowych małymi literami
     */
    public static int of(String groupKey) {
        if (groupKey == null || !GROUP_KEY.matcher(groupKey).matches()) {
            throw new IllegalArgumentException(
                    "INVALID_GROUP_KEY: klucz grupy musi mieć 64 znaki szesnastkowe zapisane małymi literami");
        }
        byte[] digest = NormalizedText.sha256((SALT + ":" + groupKey).getBytes(StandardCharsets.UTF_8));
        return (int) Long.remainderUnsigned(ByteBuffer.wrap(digest).getLong(), 100);
    }

    /** Część zbioru dla kubełka (ADR-0020, pkt 1). */
    public static Part partOf(int bucket) {
        if (bucket < 0 || bucket > 99) {
            throw new IllegalArgumentException("kubełek spoza 0–99: " + bucket);
        }
        if (bucket < 10) {
            return Part.VALIDATION;
        }
        return bucket < 15 ? Part.TEST_RESERVE : Part.TRAIN;
    }

    /** Części zbioru: {@code [0, 10)} validation, {@code [10, 15)} rezerwa testowa, {@code [15, 100)} train. */
    public enum Part {
        VALIDATION,
        /** Grupy rezerwy nie trafiają do treningu i nie liczą się do progu N (ADR-0020, pkt 3). */
        TEST_RESERVE,
        TRAIN
    }
}
