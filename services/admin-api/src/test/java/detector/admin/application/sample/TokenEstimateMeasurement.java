package detector.admin.application.sample;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.sample.AdmissionChecks.TokenRange;
import detector.admin.application.view.CheckStatus;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pomiar szacunku tokenów względem spaCy (U-05), uruchamiany ręcznie na pliku z {@code scripts/spacy_token_counts.py}:
 * {@code ./mvnw test -Dtest=TokenEstimateMeasurement -Dtoken.counts=/tmp/token-counts.jsonl}. Wynik jest w README.
 *
 * <p>Najważniejsza liczba to odsetek tekstów, którym szacunek daje {@code failed}, choć spaCy mieści je w zakresie
 * 300–800 (fałszywe odrzucenie przy przyjęciu). Pas {@code warning} ±15 % ma go utrzymać przy zerze.
 */
@EnabledIfSystemProperty(named = "token.counts", matches = ".+")
class TokenEstimateMeasurement {

    @Test
    void estimateAgainstSpacy() throws IOException {
        JsonMapper json = JsonMapper.builder().build();
        TokenEstimator estimator = new TokenEstimator();
        List<String> lines = Files.readAllLines(Path.of(System.getProperty("token.counts")), StandardCharsets.UTF_8);
        double[] relative = new double[lines.size()];
        int falseFailed = 0;
        int missedFailed = 0;
        int inRange = 0;
        int outOfRange = 0;
        for (int i = 0; i < lines.size(); i++) {
            JsonNode row = json.readTree(lines.get(i));
            int spacy = row.get("spacy_tokens").asInt();
            int estimate = estimator.estimate(row.get("text").asString());
            relative[i] = (estimate - spacy) / (double) Math.max(spacy, 1);
            CheckStatus status = AdmissionChecks.tokenRange(estimate, TokenRange.DEFAULT).status();
            boolean spacyInRange = spacy >= 300 && spacy <= 800;
            if (spacyInRange) {
                inRange++;
                if (status == CheckStatus.FAILED) {
                    falseFailed++;
                }
            } else {
                outOfRange++;
                if (status == CheckStatus.PASSED) {
                    missedFailed++;
                }
            }
        }
        double[] abs = Arrays.stream(relative).map(Math::abs).sorted().toArray();
        System.out.printf(Locale.ROOT, "teksty: %d; średni błąd względny %+.3f; mediana |błędu| %.3f; p95 %.3f; maks %.3f%n",
                relative.length, Arrays.stream(relative).average().orElse(0), abs[abs.length / 2],
                abs[(int) (abs.length * 0.95)], abs[abs.length - 1]);
        System.out.printf(Locale.ROOT, "w zakresie wg spaCy: %d, z tego failed wg szacunku: %d%n", inRange, falseFailed);
        System.out.printf(Locale.ROOT, "poza zakresem wg spaCy: %d, z tego passed wg szacunku: %d%n", outOfRange, missedFailed);
        assertThat(relative).isNotEmpty();
    }
}
