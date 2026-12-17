package detector.admin.web.http;

import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.regex.Pattern;

/** Identyfikatory żądań: UUIDv7 (RFC 9562) generowane przez panel i walidacja nagłówka {@code X-Request-Id}. */
final class RequestIds {

    private static final Pattern CANONICAL_UUID =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private RequestIds() {
    }

    /** UUIDv7: 48 bitów czasu w ms, wersja 7, wariant IETF, reszta losowa — identyfikatory rosną z czasem. */
    static UUID uuidV7(long epochMillis, Random random) {
        long msb = (epochMillis << 16) | 0x7000L | (random.nextInt() & 0x0FFFL);
        long lsb = (random.nextLong() & 0x3FFF_FFFF_FFFF_FFFFL) | 0x8000_0000_0000_0000L;
        return new UUID(msb, lsb);
    }

    /** Nagłówek klienta w postaci kanonicznej UUID (małe litery) albo pusto — nic innego nie trafia do logów. */
    static Optional<String> accept(String header) {
        if (header == null || !CANONICAL_UUID.matcher(header).matches()) {
            return Optional.empty();
        }
        return Optional.of(header.toLowerCase(Locale.ROOT));
    }
}
