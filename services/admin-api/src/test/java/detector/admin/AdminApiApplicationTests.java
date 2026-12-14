package detector.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Szkielet M01: kontekst, baza (PostgreSQL 16 + Flyway), prekompilowane szablony JTE i health check. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresContainerConfiguration.class)
class AdminApiApplicationTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Flyway flyway;

    @Test
    void connectsToPostgres16() {
        String version = jdbc.queryForObject("SHOW server_version", String.class);
        assertThat(version).startsWith("16.");
    }

    @Test
    void flywayIsConfiguredOnTheMigrationDirectory() {
        assertThat(flyway.getConfiguration().getLocations())
                .extracting(Object::toString)
                .contains("classpath:db/migration");
    }

    @Test
    void rendersPagesFromPrecompiledTemplates() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(">Logowanie</h1>")));
    }

    @Test
    void overviewWithoutPortImplementationIsUnavailable() throws Exception {
        // Domyślny profil nie ma jeszcze realizacji portów admin-ui (R03/P09) — widok odpowiada 503, kontekst startuje.
        mockMvc.perform(get("/admin")).andExpect(status().isServiceUnavailable());
    }

    @Test
    void healthEndpointIsUpWithAwsDisabled() throws Exception {
        // Domyślnie detector.aws.enabled=false: aplikacja działa bez AWS, a status aliasu championa jest nieznany.
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.championAlias.status").value("UNKNOWN"))
                .andExpect(jsonPath("$.components.championAlias.details.detail")
                        .value(org.hamcrest.Matchers.containsString("detector.aws.enabled=false")));
    }
}
