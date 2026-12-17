package detector.admin.language;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.sample.LanguageDetector.Detection;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

class LinguaLanguageDetectorTest {

    private static final LinguaLanguageDetector DETECTOR = new LinguaLanguageDetector();

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            pl | Wczoraj po południu poszliśmy z dziećmi do parku, a potem zjedliśmy obiad u babci, która upiekła sernik.
            en | Yesterday afternoon we went to the park with the children and then had dinner at grandmother's house.
            cs | Včera odpoledne jsme šli s dětmi do parku a potom jsme obědvali u babičky, která upekla tvarohový koláč.
            de | Gestern Nachmittag sind wir mit den Kindern in den Park gegangen und haben danach bei Oma gegessen.
            uk | Вчора після обіду ми пішли з дітьми до парку, а потім обідали у бабусі, яка спекла сирник.
            """)
    void detectsTheLanguage(String expected, String text) {
        Optional<Detection> detection = DETECTOR.detect(text);
        assertThat(detection).isPresent();
        assertThat(detection.get().language()).isEqualTo(expected);
    }

    @Test
    void polishProseIsConfident() {
        String text = "Rada gminy przyjęła wczoraj uchwałę w sprawie budowy nowej szkoły podstawowej. Inwestycja ma "
                + "kosztować kilkanaście milionów złotych, a pierwsi uczniowie rozpoczną w niej naukę za dwa lata.";
        assertThat(DETECTOR.detect(text)).get().satisfies(d -> {
            assertThat(d.language()).isEqualTo("pl");
            assertThat(d.confidence()).isGreaterThanOrEqualTo(0.8);
        });
    }

    @Test
    void textWithoutLettersHasNoLanguage() {
        assertThat(DETECTOR.detect("12345 678 — 90 %")).isEmpty();
    }

    /**
     * Pomiar na tekstach korpusu (plik z {@code scripts/spacy_token_counts.py}, wszystkie polskie):
     * {@code ./mvnw test -Dtest=LinguaLanguageDetectorTest -Dtoken.counts=/tmp/token-counts.jsonl}.
     */
    @Test
    @EnabledIfSystemProperty(named = "token.counts", matches = ".+")
    void measureOnCorpus() throws IOException {
        JsonMapper json = JsonMapper.builder().build();
        List<String> texts = Files.readAllLines(Path.of(System.getProperty("token.counts")), StandardCharsets.UTF_8)
                .stream().map(line -> json.readTree(line).get("text").asString()).toList();
        Runtime rt = Runtime.getRuntime();
        System.gc();
        long before = rt.totalMemory() - rt.freeMemory();
        LinguaLanguageDetector fresh = new LinguaLanguageDetector();
        long started = System.nanoTime();
        int polish = 0;
        int confident = 0;
        for (String text : texts) {
            Optional<Detection> d = fresh.detect(text);
            if (d.isPresent() && d.get().language().equals("pl")) {
                polish++;
                if (d.get().confidence() >= 0.8) {
                    confident++;
                }
            }
        }
        double ms = (System.nanoTime() - started) / 1e6;
        System.gc();
        long after = rt.totalMemory() - rt.freeMemory();
        System.out.printf(Locale.ROOT, "teksty: %d; pl: %d; pl z pewnością ≥ 0,8: %d; czas: %.0f ms (%.2f ms/tekst); "
                        + "pamięć po wczytaniu modeli: +%d MB%n", texts.size(), polish, confident, ms, ms / texts.size(),
                (after - before) / (1024 * 1024));
        assertThat(polish).isPositive();
    }
}
