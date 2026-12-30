package detector.admin.contracts;

import static org.assertj.core.api.Assertions.assertThat;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Kontrakty pipeline'u (R01) widziane od strony Javy: te same schematy i fikstury co w
 * {@code contracts/tests} (Python) muszą dawać ten sam werdykt walidatora w admin-api, które jest
 * producentem job-params, dataset-manifest i sample-record oraz konsumentem step-result, job-event,
 * evaluation-report i inference-log (ADR-0011, AGENTS.md zasada 8).
 *
 * <p>Niezmienniki spoza JSON Schema sprawdza tylko strona Pythona ({@code pipeline_invariants.py});
 * admin-api pilnuje ich w kodzie ingestu (R05, R07).
 */
class PipelineContractFixturesTest {

    private static final Path CONTRACTS = Path.of(System.getProperty("user.dir"), "..", "..", "contracts", "pipeline")
            .normalize();
    private static final List<String> NAMES = List.of(
            "job-params", "step-result", "job-event", "dataset-manifest", "evaluation-report", "sample-record",
            "inference-log", "model-metadata", "generated-text");
    private static final SchemaRegistry REGISTRY = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);

    @Test
    void contractsDirectoryIsReachableFromTheModule() {
        assertThat(CONTRACTS.resolve("job-params.v1.schema.json"))
                .as("testy uruchamiamy z services/admin-api w pełnym checkoucie repozytorium")
                .isRegularFile();
    }

    @ParameterizedTest(name = "{0}/{1}")
    @MethodSource("validFixtures")
    void validFixturePassesSchema(String contract, String fixture) {
        assertThat(errors(contract, CONTRACTS.resolve("fixtures").resolve(contract).resolve(fixture))).isEmpty();
    }

    @ParameterizedTest(name = "{0}/invalid/{1}")
    @MethodSource("invalidFixtures")
    void invalidFixtureIsRejected(String contract, String fixture) {
        assertThat(errors(contract, CONTRACTS.resolve("fixtures").resolve(contract).resolve("invalid").resolve(fixture)))
                .isNotEmpty();
    }

    @Test
    void batchStateChangeOnTheSameQueueIsNotAWorkerEvent() {
        Path event = CONTRACTS.resolve("fixtures/job-event/external/batch-job-state-change.json");
        assertThat(errors("job-event", event)).isNotEmpty();
    }

    static Stream<Arguments> validFixtures() {
        return NAMES.stream().flatMap(name -> jsonFiles(CONTRACTS.resolve("fixtures").resolve(name))
                .map(file -> Arguments.of(name, file)));
    }

    static Stream<Arguments> invalidFixtures() {
        return NAMES.stream().flatMap(name -> jsonFiles(CONTRACTS.resolve("fixtures").resolve(name).resolve("invalid"))
                .map(file -> Arguments.of(name, file)));
    }

    private static List<Error> errors(String contract, Path document) {
        Schema schema = REGISTRY.getSchema(read(CONTRACTS.resolve(contract + ".v1.schema.json")), InputFormat.JSON);
        return schema.validate(read(document), InputFormat.JSON);
    }

    private static Stream<String> jsonFiles(Path dir) {
        try (Stream<Path> files = Files.list(dir)) {
            List<String> names = files.filter(p -> p.toString().endsWith(".json")).map(p -> p.getFileName().toString())
                    .sorted().toList();
            assertThat(names).as("fikstury w %s", dir).isNotEmpty();
            return names.stream();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
