package detector.admin.web.samples;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.persistence.DbFixtures;
import detector.admin.web.SignedInAdmin;
import java.nio.charset.StandardCharsets;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Import próbek przez stronę panelu na prawdziwym adapterze R03 i PostgreSQL, bez atrap. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresContainerConfiguration.class)
@SignedInAdmin
@Transactional
class SampleImportDatabaseTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void duplicateAndWrongDomainAreReportedAndATooShortRecordWaitsWithAFailedCheck() throws Exception {
        var db = new DbFixtures(jdbc);
        long existing = db.humanSample();
        db.sampleText(existing, "Tekst, który już jest w bazie.");
        var file = new MockMultipartFile("file", "probki.jsonl", "application/x-ndjson", """
                {"text": "Tekst, który już jest w bazie."}
                {"text": "Rekord ze złą domeną.", "domain": "kosmos"}
                {"text": "Za krótki tekst.", "domain": "blog", "license": "CC-BY-4.0"}
                """.getBytes(StandardCharsets.UTF_8));

        Document report = Jsoup.parse(mvc.perform(multipart("/admin/samples/import").file(file))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));

        assertThat(report.select("#sample-import [role=status]").text())
                .isEqualTo("Rekordy: 3, przyjęte: 1, odrzucone: 2.");
        var rows = report.select("tbody tr");
        assertThat(rows.eachAttr("data-issue-code")).containsExactly("EXACT_DUPLICATE", "UNKNOWN");
        assertThat(rows.get(0).text()).contains("text (treść)", "Duplikat istniejącej próbki.");
        assertThat(rows.get(0).select("a").attr("href")).isEqualTo("/admin/samples/" + existing);
        assertThat(rows.get(1).text()).contains("domain (domena)", "Nie ma aktywnej domeny o tym kodzie.");

        // Za krótki rekord nie jest błędem importu (U-05): próbka czeka na decyzję z niezaliczoną kontrolą długości.
        String created = report.select("#sample-import a[href^=/admin/samples/]").attr("href");
        Document sample = Jsoup.parse(mvc.perform(get(created)).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
        assertThat(sample.text()).contains("Długość", "niezaliczone", "zakres 300–800");
    }
}
