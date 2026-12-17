package detector.admin.web.http;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Identyfikatory żądań: przyjmujemy tylko poprawny UUID od klienta, własne generujemy jako UUIDv7. */
class RequestIdsTest {

    private static final long NOW = 1_797_235_200_000L; // 2026-12-14T08:00:00Z

    @Test
    void generatedIdIsVersion7WithTimestampAndIetfVariant() {
        UUID id = RequestIds.uuidV7(NOW, new Random(42));

        assertThat(id.version()).isEqualTo(7);
        assertThat(id.variant()).isEqualTo(2);
        assertThat(id.getMostSignificantBits() >>> 16).isEqualTo(NOW);
    }

    @Test
    void generatedIdsAreUniqueAndSortByTime() {
        var random = new Random(1);
        var ids = new HashSet<UUID>();
        for (int i = 0; i < 1000; i++) {
            ids.add(RequestIds.uuidV7(NOW, random));
        }
        assertThat(ids).hasSize(1000);
        assertThat(RequestIds.uuidV7(NOW + 1, random).toString())
                .isGreaterThan(RequestIds.uuidV7(NOW, random).toString());
    }

    @Test
    void acceptsCanonicalUuidFromClientAndNormalisesCase() {
        assertThat(RequestIds.accept("0193C1A2-7B3C-7DEF-8123-456789ABCDEF"))
                .contains("0193c1a2-7b3c-7def-8123-456789abcdef");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "0193c1a2-7b3c-7def-8123-456789abcdeg", "0193c1a27b3c7def8123456789abcdef",
            "0193c1a2-7b3c-7def-8123-456789abcdef\nX-Injected: 1", "{0193c1a2-7b3c-7def-8123-456789abcdef}"})
    void rejectsAnythingElse(String header) {
        assertThat(RequestIds.accept(header)).isEmpty();
    }
}
