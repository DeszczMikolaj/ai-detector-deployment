package detector.admin.web.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Każda cecha schematu v2 ma polską nazwę w katalogu komunikatów i nie ma nazw cech spoza schematu. */
class FeatureLabelsTest {

    private static final Path SCHEMA = Path.of(System.getProperty("user.dir"), "..", "..", "contracts", "features",
            "feature-schema.v2.json");

    @Test
    void everyFeatureOfTheSchemaHasALabel() throws IOException {
        List<String> features = new ArrayList<>();
        JsonMapper.builder().build().readTree(SCHEMA.toFile()).get("features").forEach(f -> features.add(f.asString()));
        var messages = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/messages.properties")) {
            messages.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
        }
        List<String> labelled = messages.stringPropertyNames().stream().filter(k -> k.startsWith("feature."))
                .map(k -> k.substring("feature.".length())).toList();

        assertThat(features).hasSize(38);
        assertThat(labelled).containsExactlyInAnyOrderElementsOf(features);
        assertThat(features).allSatisfy(f -> assertThat(messages.getProperty("feature." + f)).matches("\\p{Lu}.+"));
    }
}
