package detector.admin.persistence.adminui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.web.SignedInAdmin;
import java.nio.charset.StandardCharsets;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Strona modelu z importu v1.1 (U-26) na PostgreSQL: raport ma {@code run_id = null} i nie ma championa, a klucz pliku
 * w S3 nie jest jeszcze ustalony w kontrakcie. Bramki i metryki pochodzą z bazy, brakujące sekcje mają komunikat.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresContainerConfiguration.class)
@SignedInAdmin
@Transactional
class ImportedModelPageTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void reportWithoutARunShowsWhatIsMissingInsteadOfAnError() throws Exception {
        var seed = new ModelSeed(jdbc, true);
        jdbc.update("UPDATE ml.model_registry SET model_version = 'v1.1' WHERE id = ?", seed.v3);
        jdbc.update("UPDATE ml.evaluation_report SET champion_model_id = NULL, "
                + "report_s3_uri = 's3://example-bucket/models/v1.1/report.json' WHERE id = ?", seed.report);
        assertThat(jdbc.queryForObject("SELECT run_id FROM ml.evaluation_report WHERE id = ?", Long.class,
                seed.report)).isNull();

        var page = Jsoup.parse(mvc.perform(get("/admin/models/v1.1")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));

        assertThat(page.select("#gates tbody tr")).isNotEmpty();
        assertThat(page.select("section[aria-labelledby=calibration-title]").text()).contains("Raport bez kalibracji.");
        assertThat(page.select("section[aria-labelledby=confusion-title]").text())
                .contains("Raport bez macierzy pomyłek.");
        assertThat(page.select("section[aria-labelledby=importance-title]").text()).contains("Raport bez ważności cech.");
        assertThat(page.select("section[aria-labelledby=importance-title] table")).isEmpty();
    }
}
