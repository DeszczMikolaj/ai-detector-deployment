package detector.admin.web.runs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.port.RunPort;
import detector.admin.web.SignedInAdmin;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Formularz uruchomienia na prawdziwej bazie bez próbek: niespełnione warunki i nieaktywny przycisk, bez błędu 500.
 * Wymaga {@code RunAdapter} (R05, #116); do jego merge'u testy są pomijane, potem uruchomią się same.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresContainerConfiguration.class)
@SignedInAdmin
@Transactional
class NewRunDatabaseTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectProvider<RunPort> runs;

    @BeforeEach
    void requireDatabasePort() {
        assumeTrue(runs.getIfAvailable() != null, "RunPort na bazie — czeka na merge #116");
    }

    @Test
    void emptyDatabaseShowsUnmetConditionsAndADisabledButton() throws Exception {
        var page = Jsoup.parse(mvc.perform(get("/admin/runs/new")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));

        assertThat(page.select("#run-preconditions li").eachAttr("data-precondition"))
                .containsExactly("SAMPLES", "NO_ACTIVE_RUN", "TEST_SET", "GENERATOR", "TEMPLATE");
        assertThat(page.select("[data-precondition=SAMPLES] .badge--danger")).hasSize(1);
        assertThat(page.select("[data-precondition=SAMPLES]").text()).contains("0 / 50");
        assertThat(page.select("[data-precondition=NO_ACTIVE_RUN] .badge--ok")).hasSize(1);
        assertThat(page.select("[data-precondition=TEST_SET] .badge--danger")).hasSize(1);
        assertThat(page.select("#run-form button[type=submit]").hasAttr("disabled")).isTrue();
    }

    @Test
    void startSentPastTheDisabledButtonIsAFormErrorNotAServerError() throws Exception {
        mvc.perform(post("/admin/runs").header("HX-Request", "true").param("generatorId", "-1")
                        .param("template", "rewrite:1").param("queue", "SPOT")
                        .param("idempotencyKey", UUID.randomUUID().toString()))
                .andExpect(status().isUnprocessableContent());
    }
}
