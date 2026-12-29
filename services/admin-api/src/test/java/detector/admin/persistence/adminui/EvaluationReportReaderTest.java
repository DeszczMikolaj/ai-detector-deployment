package detector.admin.persistence.adminui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Czytnik sekcji raportu na fiksturach kontraktu {@code evaluation-report.v1}. */
class EvaluationReportReaderTest {

    static final Path FIXTURES = Path.of(System.getProperty("user.dir"), "..", "..", "contracts", "pipeline",
            "fixtures", "evaluation-report").normalize();

    static byte[] fixture(String name) throws IOException {
        return Files.readAllBytes(FIXTURES.resolve(name));
    }

    @Test
    void comparisonReportGivesBothModels() throws IOException {
        var details = EvaluationReportReader.read(fixture("comparison.json"), "v7");

        assertThat(details.calibrationChallenger()).hasSize(10);
        assertThat(details.calibrationChampion()).hasSize(10);
        var bin = details.calibrationChallenger().getFirst();
        assertThat(bin.from()).isZero();
        assertThat(bin.meanPredicted()).isEqualTo(0.05);
        assertThat(bin.n()).isEqualTo(180);
        assertThat(details.confusion()).extracting(m -> m.modelVersion()).containsExactly("v1.1", "v7");
        assertThat(details.confusion().get(1).tp()).isEqualTo(1581);
        var top = details.importance().getFirst();
        assertThat(top.feature()).isEqualTo("Token_Count");
        assertThat(top.labelPl()).as("etykietę dokłada widok").isNull();
        assertThat(top.rankChampion()).isEqualTo(1);
        assertThat(top.meanAbsShapChampion()).isEqualTo(0.85);
    }

    @Test
    void importWithoutChampionLeavesChampionSectionsEmpty() throws IOException {
        var details = EvaluationReportReader.read(fixture("import-v1.1.json"), "v1.1");

        assertThat(details.calibrationChampion()).isEmpty();
        assertThat(details.confusion()).singleElement().satisfies(m -> assertThat(m.modelVersion()).isEqualTo("v1.1"));
        assertThat(details.importance().getFirst().meanAbsShapChampion()).isNaN();
        assertThat(details.importance().getFirst().rankChampion()).isZero();
    }

    @Test
    void reportOfAnotherModelIsRejected() throws IOException {
        assertThatIllegalArgumentException().isThrownBy(() -> EvaluationReportReader.read(fixture("comparison.json"),
                "v3")).withMessageContaining("v7");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"schema_version\":\"2.0\",\"challenger\":{\"model_version\":\"v7\"}}",
            "{\"schema_version\":\"1.0\",\"challenger\":{\"model_version\":\"v7\"}}",
            "{\"schema_version\":\"1.0\",\"challenger\":{\"model_version\":\"v7\"},\"calibration\":{\"challenger\":{\"bins\":[{\"from\":\"0\",\"to\":0.1,\"n\":1}]}},\"confusion\":[],\"importance\":[]}",
            "{\"schema_version\":\"1.0\",\"challenger\":{\"model_version\":\"v7\"},\"calibration\":{\"challenger\":{\"bins\":[]}},\"confusion\":{},\"importance\":[]}",
            "{\"schema_version\":\"1.0\",\"challenger\":{\"model_version\":\"v7\"},\"calibration\":{\"challenger\":{\"bins\":[]}},\"confusion\":[{\"model_version\":\"v7\",\"threshold\":0.5,\"tn\":1.5,\"fp\":0,\"fn\":0,\"tp\":0}],\"importance\":[]}",
            "{\"schema_version\":1,\"challenger\":{\"model_version\":\"v7\"}}"})
    void reportOutsideTheContractIsRejected(String json) {
        assertThatIllegalArgumentException().isThrownBy(() ->
                EvaluationReportReader.read(json.getBytes(StandardCharsets.UTF_8), "v7"));
    }
}
