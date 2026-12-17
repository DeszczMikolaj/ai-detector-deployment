package detector.admin.application.text;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Wspólne wektory reguły normalizacji i kubełka ({@code contracts/text/vectors.v1.json}, U-27, ADR-0026). Te same
 * wektory sprawdza Python ({@code packages/features/tests/test_text.py}); rozjazd psuje duplikaty i podział.
 */
class TextRulesVectorsTest {

    private static final Path VECTORS = Path.of(System.getProperty("user.dir"), "..", "..", "contracts", "text",
            "vectors.v1.json").normalize();
    private static final JsonNode ROOT = read();

    private static JsonNode read() {
        try {
            return JsonMapper.builder().build().readTree(Files.readString(VECTORS, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("brak wektorów " + VECTORS, e);
        }
    }

    private static Stream<Arguments> cases(String list) {
        List<Arguments> out = new ArrayList<>();
        ROOT.get(list).forEach(c -> out.add(Arguments.of(c.get("id").asString(), c)));
        return out.stream();
    }

    static Stream<Arguments> normalization() {
        return cases("normalization");
    }

    static Stream<Arguments> splitBucket() {
        return cases("split_bucket");
    }

    @Test
    void vectorsMatchRuleVersionAndSalt() {
        assertThat(ROOT.get("normalization_version").asString()).isEqualTo(TextNormalizer.VERSION);
        assertThat(ROOT.get("split_salt").asString()).isEqualTo(SplitBucket.SALT);
        assertThat(ROOT.get("normalization").size()).isGreaterThanOrEqualTo(18);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("normalization")
    void normalizationVector(String id, JsonNode c) {
        String input = c.get("input").asString();
        if (c.has("error")) {
            assertThatThrownBy(() -> NormalizedText.of(input))
                    .isInstanceOfSatisfying(TextNormalizationException.class,
                            e -> assertThat(e.code().name()).isEqualTo(c.get("error").asString()));
            return;
        }
        NormalizedText n = NormalizedText.of(input);
        assertThat(n.text()).isEqualTo(c.get("normalized").asString());
        assertThat(n.sha256()).isEqualTo(c.get("text_sha256").asString());
        assertThat(n.charCount()).isEqualTo(c.get("char_count").asInt());
        assertThat(NormalizedText.sha256Hex(n.text())).isEqualTo(n.sha256());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("splitBucket")
    void splitBucketVector(String id, JsonNode c) {
        String key = c.get("group_key").asString();
        if (c.has("error")) {
            assertThatThrownBy(() -> SplitBucket.of(key))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageStartingWith(c.get("error").asString());
            return;
        }
        assertThat(SplitBucket.of(key)).isEqualTo(c.get("split_bucket").asInt());
    }

    @Test
    void normalizationIsIdempotent() {
        ROOT.get("normalization").forEach(c -> {
            if (c.has("normalized")) {
                String normalized = c.get("normalized").asString();
                assertThat(TextNormalizer.normalize(normalized)).as(c.get("id").asString()).isEqualTo(normalized);
            }
        });
    }

    @Test
    void trimCharsMatchTheRule() {
        // Lista z kroku 4 reguły: właściwość Unicode White_Space oraz U+FEFF — jak test_trim_chars_match_the_rule.
        List<Integer> expected = new ArrayList<>(IntStream.rangeClosed(0x0009, 0x000D).boxed().toList());
        expected.addAll(List.of(0x0020, 0x0085, 0x00A0, 0x1680));
        expected.addAll(IntStream.rangeClosed(0x2000, 0x200A).boxed().toList());
        expected.addAll(List.of(0x2028, 0x2029, 0x202F, 0x205F, 0x3000, 0xFEFF));
        assertThat(TextNormalizer.TRIM_CHARS.chars().sorted().boxed().toList()).isEqualTo(expected);
    }

    @Test
    void javaStripTrimsOtherCharactersThanTheRule() {
        // Dlatego NewSample nie używa strip(): U+001F nie jest znakiem białym w regule, a strip() go obcina.
        String unitSeparator = "\u001fTekst";
        assertThat(unitSeparator.strip()).isEqualTo("Tekst");
        assertThat(TextNormalizer.normalize(unitSeparator)).isEqualTo(unitSeparator);
        // …a U+00A0 jest znakiem białym w regule, którego strip() nie obcina.
        assertThat(" Tekst".strip()).isEqualTo(" Tekst");
        assertThat(TextNormalizer.normalize(" Tekst")).isEqualTo("Tekst");
    }

    @Test
    void nullIsEmptyAfterNormalization() {
        assertThatThrownBy(() -> TextNormalizer.normalize(null))
                .isInstanceOfSatisfying(TextNormalizationException.class,
                        e -> assertThat(e.code()).isEqualTo(TextNormalizationException.Code.EMPTY_AFTER_NORMALIZATION));
    }

    @Test
    void surrogatePairsAreKeptAndLoneLowSurrogateIsRejected() {
        assertThat(TextNormalizer.normalize("😀")).isEqualTo("😀");
        assertThatThrownBy(() -> TextNormalizer.normalize("a\udc00b"))
                .isInstanceOfSatisfying(TextNormalizationException.class,
                        e -> assertThat(e.code()).isEqualTo(TextNormalizationException.Code.UNPAIRED_SURROGATE));
        assertThatThrownBy(() -> TextNormalizer.normalize("a\ud800"))
                .isInstanceOf(TextNormalizationException.class);
    }

    @Test
    void toStringOmitsText() {
        assertThat(NormalizedText.of("Poufny tekst").toString()).doesNotContain("Poufny").contains("chars=12");
    }

    @Test
    void bucketPartsFollowAdr0020() {
        assertThat(SplitBucket.partOf(0)).isEqualTo(SplitBucket.Part.VALIDATION);
        assertThat(SplitBucket.partOf(9)).isEqualTo(SplitBucket.Part.VALIDATION);
        assertThat(SplitBucket.partOf(10)).isEqualTo(SplitBucket.Part.TEST_RESERVE);
        assertThat(SplitBucket.partOf(14)).isEqualTo(SplitBucket.Part.TEST_RESERVE);
        assertThat(SplitBucket.partOf(15)).isEqualTo(SplitBucket.Part.TRAIN);
        assertThat(SplitBucket.partOf(99)).isEqualTo(SplitBucket.Part.TRAIN);
        assertThatThrownBy(() -> SplitBucket.partOf(100)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SplitBucket.partOf(-1)).isInstanceOf(IllegalArgumentException.class);
    }
}
