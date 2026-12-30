package detector.admin.events;

import static detector.admin.events.InferenceLogFixtures.FEATURE_NAMES;
import static detector.admin.events.InferenceLogFixtures.PARSER;
import static detector.admin.events.InferenceLogFixtures.object;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

/** Konsument przyjmuje każdą poprawną fiksturę kontraktu i odrzuca każdą niepoprawną, także niezmienniki z README. */
class InferenceLogParserTest {

    static List<Path> validFixtures() {
        return InferenceLogFixtures.valid();
    }

    static List<Path> invalidFixtures() {
        return InferenceLogFixtures.invalid();
    }

    @ParameterizedTest
    @MethodSource("validFixtures")
    void acceptsEveryValidFixture(Path fixture) {
        InferenceLogMessage message = PARSER.parse(InferenceLogFixtures.read(fixture));

        assertThat(message.textSha256()).hasSize(64);
        if (message.rejected()) {
            assertThat(message.aiProbability()).isNull();
            assertThat(message.features()).isNull();
            assertThat(message.oodFeatures()).isEmpty();
        } else {
            assertThat(message.features()).hasSize(FEATURE_NAMES.size());
            assertThat(message.topFeatures()).isNotEmpty();
        }
    }

    @ParameterizedTest
    @MethodSource("invalidFixtures")
    void rejectsEveryInvalidFixture(Path fixture) {
        assertThatThrownBy(() -> PARSER.parse(InferenceLogFixtures.read(fixture)))
                .isInstanceOf(InvalidMessageException.class);
    }

    @Test
    void mapsEveryFieldOfAnEvaluation() {
        InferenceLogMessage m = PARSER.parse(InferenceLogFixtures.read("evaluated-windows-ood.json"));

        assertThat(m.requestId()).isEqualTo(UUID.fromString("0193b2a4-7c1e-7f00-8000-000000000102"));
        assertThat(m.createdAt()).isEqualTo(Instant.parse("2026-12-10T09:31:05Z"));
        assertThat(m.modelVersion()).isEqualTo("v1.1");
        assertThat(m.featureSchemaVersion()).isEqualTo("2");
        assertThat(m.charCount()).isEqualTo(6296);
        assertThat(m.tokenCount()).isEqualTo(1260);
        assertThat(m.errorCode()).isNull();
        assertThat(m.aiProbability()).isEqualTo(0.47);
        assertThat(m.logit()).isEqualTo(-0.120144);
        assertThat(m.category()).isEqualTo("ambiguous");
        assertThat(m.outOfDistribution()).isTrue();
        assertThat(m.oodFeatures()).containsExactly("Zipf_MAPE", "RQA_Determinism", "NVG_Clustering");
        assertThat(m.topFeatures()).hasSize(5);
        assertThat(m.windowCount()).isEqualTo(8);
        assertThat(m.mixedContentFlag()).isTrue();
        assertThat(m.coldStart()).isFalse();
        assertThat(m.processingMs()).isEqualTo(2310);
    }

    @Test
    void mapsARejectionWithoutResult() {
        InferenceLogMessage m = PARSER.parse(InferenceLogFixtures.read("rejected-text-too-long.json"));

        assertThat(m.rejected()).isTrue();
        assertThat(m.errorCode()).isEqualTo("TEXT_TOO_LONG");
        assertThat(m.tokenCount()).isNull();
        assertThat(m.category()).isNull();
        assertThat(m.windowCount()).isNull();
        assertThat(m.topFeatures()).isEmpty();
    }

    @Test
    void ignoresUnknownFieldsSoTheyNeverReachTheDatabase() {
        ObjectNode doc = object("evaluated-whole.json");
        doc.put("text", "tekst klienta, który nie może trafić do bazy");

        InferenceLogMessage m = PARSER.parse(doc.toString());

        assertThat(m.toString()).doesNotContain("tekst klienta");
    }

    static List<Object[]> brokenInvariants() {
        return List.<Object[]>of(
                broken("features-too-short", d -> d.withArray("features").remove(0), "features"),
                broken("features-not-number", d -> d.withArray("features").set(0, "x"), "features"),
                broken("unknown-ood-feature", d -> d.withArray("ood_features").add("Nie_Ma"), "ood_features"),
                broken("repeated-top-feature", d -> d.withArray("top_features").set(1,
                        d.withArray("top_features").get(0)), "top_features"),
                broken("evaluation-without-top", d -> d.withArray("top_features").removeAll(), "top_features"),
                broken("unknown-schema", d -> d.put("feature_schema_version", "9"), "schematu cech"),
                broken("missing-field", d -> d.remove("cold_start"), "cold_start"),
                broken("probability-above-one", d -> d.put("ai_probability", 1.5), "ai_probability"),
                broken("unknown-category", d -> d.put("category", "robot"), "kategoria"),
                broken("token-count-negative", d -> d.put("token_count", -1), "token_count"),
                broken("char-count-zero", d -> d.put("char_count", 0), "char_count"),
                broken("request-id-uppercase", d -> d.put("request_id", "0193B2A4-7C1E-7F00-8000-000000000101"),
                        "request_id"),
                broken("evaluation-without-window-count", d -> d.putNull("window_count"), "window_count"),
                broken("cold-start-not-boolean", d -> d.put("cold_start", "nie"), "cold_start"),
                broken("logit-not-number", d -> d.put("logit", "duży"), "logit"));
    }

    private static Object[] broken(String name, Consumer<ObjectNode> change, String reason) {
        return new Object[] {name, change, reason};
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("brokenInvariants")
    void rejectsBrokenInvariant(String name, Consumer<ObjectNode> change, String reason) {
        ObjectNode doc = object("evaluated-whole.json");
        change.accept(doc);

        assertThatThrownBy(() -> PARSER.parse(doc.toString()))
                .isInstanceOf(InvalidMessageException.class)
                .hasMessageContaining(reason);
    }

    @Test
    void rejectsRejectionWithFeatureList() {
        ObjectNode doc = object("rejected-text-too-short.json");
        doc.withArray("ood_features").add("TTR");

        assertThatThrownBy(() -> PARSER.parse(doc.toString())).hasMessageContaining("odrzucenie z listą cech");
    }

    @Test
    void rejectsTextTooShortWithoutTokenCount() {
        ObjectNode doc = object("rejected-text-too-short.json");
        doc.putNull("token_count");

        assertThatThrownBy(() -> PARSER.parse(doc.toString())).hasMessageContaining("TEXT_TOO_LONG");
    }

    @Test
    void rejectsSomethingThatIsNotAnObject() {
        assertThatThrownBy(() -> PARSER.parse("[1, 2]")).hasMessageContaining("obiektem JSON");
        assertThatThrownBy(() -> PARSER.parse("{nie json")).hasMessageContaining("dokumentem JSON");
    }

    @Test
    void featureNamesMatchTheSchemaOfTheFeaturePackage() {
        assertThat(FEATURE_NAMES).hasSize(38).startsWith("Token_Count", "Char_Length");
    }
}
