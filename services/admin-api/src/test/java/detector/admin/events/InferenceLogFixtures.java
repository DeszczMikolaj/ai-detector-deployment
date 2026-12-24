package detector.admin.events;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Fikstury kontraktu {@code inference-log.v1} z {@code contracts/pipeline/fixtures/inference-log/}. */
final class InferenceLogFixtures {

    static final Path DIR = Path.of(System.getProperty("user.dir"), "..", "..", "contracts", "pipeline", "fixtures",
            "inference-log").normalize();
    static final JsonMapper JSON = JsonMapper.builder().build();

    /** Nazwy cech schematu 2 z fikstury metadanych modelu (ta sama lista co seed V8 i FEATURE_NAMES). */
    static final List<String> FEATURE_NAMES = featureNames();

    static final InferenceLogParser PARSER = new InferenceLogParser(
            version -> "2".equals(version) ? Optional.of(FEATURE_NAMES) : Optional.empty());

    private InferenceLogFixtures() {
    }

    static List<Path> valid() {
        return list(DIR);
    }

    static List<Path> invalid() {
        return list(DIR.resolve("invalid"));
    }

    static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String read(String name) {
        return read(DIR.resolve(name));
    }

    /** Fikstura jako obiekt do modyfikacji w teście. */
    static ObjectNode object(String name) {
        return (ObjectNode) JSON.readTree(read(name));
    }

    private static List<Path> list(Path dir) {
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> featureNames() {
        Path metadata = DIR.resolveSibling("model-metadata").resolve("pipeline-train.json");
        JsonNode names = JSON.readTree(read(metadata)).get("feature_names");
        return names.valueStream().map(JsonNode::asString).toList();
    }
}
