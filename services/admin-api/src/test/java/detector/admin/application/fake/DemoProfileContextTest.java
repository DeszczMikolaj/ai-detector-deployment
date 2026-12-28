package detector.admin.application.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.application.port.ChampionStatePort;
import detector.admin.application.port.OverviewPort;
import javax.sql.DataSource;
import detector.admin.web.SignedInAdmin;
import org.flywaydb.core.Flyway;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Profil {@code fake,demo} (D5): kontekst startuje bez Dockera i bazy — brak DataSource, Flyway i beanów persistence,
 * a przegląd działa na atrapach. Odpowiada {@code ./mvnw spring-boot:run -Dspring-boot.run.profiles=fake,demo}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"fake", "demo"})
@SignedInAdmin
class DemoProfileContextTest {

    @Autowired
    ApplicationContext context;

    @Autowired
    MockMvc mvc;

    @Test
    void startsWithoutDatabase() {
        assertThat(context.getBeanNamesForType(DataSource.class)).isEmpty();
        assertThat(context.getBeanNamesForType(Flyway.class)).isEmpty();
        assertThat(context.getBeanDefinitionNames())
                .noneMatch(name -> {
                    String type = context.getType(name) == null ? "" : context.getType(name).getName();
                    return type.startsWith(DemoConfiguration.PERSISTENCE_PACKAGE);
                });
    }

    @Test
    void championComesFromFakes() {
        var champion = context.getBean(ChampionStatePort.class).recordedChampion();
        assertThat(champion).hasValueSatisfying(c -> {
            assertThat(c.version()).isEqualTo("14");
            assertThat(c.modelUri()).endsWith("/models/v2/");
        });
    }

    @Test
    void overviewRendersDemoDataAndPollsWithVersion() throws Exception {
        long version = context.getBean(OverviewPort.class).overview(0).orElseThrow().version();

        var doc = Jsoup.parse(mvc.perform(get("/admin")).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString());
        assertThat(doc.select("#champion-title + p").text()).isEqualTo("v2");
        assertThat(doc.select("#overview-status").attr("hx-get")).endsWith("?v=" + version);

        mvc.perform(get("/admin/fragments/overview-status").queryParam("v", String.valueOf(version))
                .header("HX-Request", "true")).andExpect(status().isNoContent());
        mvc.perform(get("/admin/fragments/overview-status").queryParam("v", "0")
                .header("HX-Request", "true")).andExpect(status().isOk());
    }

    @Test
    void modelsCatalogAndAuditRenderOnFakes() throws Exception {
        var models = Jsoup.parse(mvc.perform(get("/admin/models")).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString());
        assertThat(models.select("tbody th a").eachText()).containsExactly("v2", "v1");

        var champion = Jsoup.parse(mvc.perform(get("/admin/models/v2")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
        assertThat(champion.select("#gates tbody tr")).hasSize(6);
        assertThat(champion.select("h1").text()).isEqualTo("Model v2");

        var archived = Jsoup.parse(mvc.perform(get("/admin/models/v1")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
        assertThat(archived.text()).contains("Ten model nie ma raportu ewaluacji");

        mvc.perform(get("/admin/models/v7")).andExpect(status().isNotFound());
        var generators = Jsoup.parse(mvc.perform(get("/admin/generators")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
        assertThat(generators.select("tbody tr")).isNotEmpty();
        var audit = Jsoup.parse(mvc.perform(get("/admin/audit")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
        assertThat(audit.select("#audit tbody tr")).isNotEmpty();
    }

    @Test
    void logoutEndsTheSessionAndThePanelAsksForLoginAgain() throws Exception {
        mvc.perform(post("/logout")).andExpect(redirectedUrl("/login?logout"));
        mvc.perform(get("/admin").with(anonymous())).andExpect(redirectedUrl("/login"));
    }

    @Test
    void panelStillRequiresLogin() throws Exception {
        mvc.perform(get("/admin").with(anonymous())).andExpect(redirectedUrl("/login"));
        mvc.perform(formLogin().user("admin").password("example-wrong-password"))
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    void healthIsUpWithoutDatabase() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
