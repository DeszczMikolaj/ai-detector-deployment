package detector.admin.application.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.web.SignedInAdmin;
import java.util.UUID;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Uruchomienia na atrapach ({@code fake,demo}): formularz z warunkami z portu, walidacja pól i kolejki on-demand,
 * idempotencja, 409 przy trwającym uruchomieniu, polling etapów 204/200/286 i anulowanie.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"fake", "demo"})
@SignedInAdmin
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class RunsFlowTest {

    @Autowired
    MockMvc mvc;

    private Document html(RequestBuilder request, int status) throws Exception {
        return Jsoup.parse(mvc.perform(request).andExpect(status().is(status)).andReturn().getResponse()
                .getContentAsString());
    }

    private MockHttpServletRequestBuilder start(String key) {
        return post("/admin/runs").header("HX-Request", "true").param("generatorId", "1")
                .param("template", "rewrite:3").param("queue", "SPOT").param("idempotencyKey", key);
    }

    @Test
    void formShowsPreconditionsFromThePortAndValidatesChoices() throws Exception {
        mvc.perform(get("/admin/runs")).andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "/admin/runs/new"));
        var form = html(get("/admin/runs/new"), 200);
        assertThat(form.select("#run-preconditions li").eachAttr("data-precondition"))
                .containsExactly("SAMPLES", "NO_ACTIVE_RUN", "TEST_SET", "GENERATOR", "TEMPLATE");
        assertThat(form.select("#run-preconditions .badge--ok")).hasSize(5);
        assertThat(form.select("#run-form button[type=submit]").hasAttr("disabled")).isFalse();
        assertThat(form.select("input[name=queue][checked]").val()).isEqualTo("SPOT");
        assertThat(form.select("#run-template option").eachAttr("value")).contains("rewrite:3", "continue:2");
        String key = form.select("input[name=idempotencyKey]").val();
        assertThat(UUID.fromString(key)).isNotNull();
        assertThat(form.select("nav a[aria-current=page]").text()).isEqualTo("Douczanie");

        var noTemplate = Jsoup.parseBodyFragment(mvc.perform(post("/admin/runs").header("HX-Request", "true")
                        .param("generatorId", "1").param("queue", "SPOT").param("idempotencyKey", key))
                .andExpect(status().isUnprocessableContent()).andReturn().getResponse().getContentAsString());
        assertThat(noTemplate.select("#run-template-error").text()).contains("Wybierz szablon promptu.");
        assertThat(noTemplate.select("input[name=idempotencyKey]").val()).isEqualTo(key);

        var onDemand = Jsoup.parseBodyFragment(mvc.perform(post("/admin/runs").header("HX-Request", "true")
                        .param("generatorId", "1").param("template", "rewrite:3").param("queue", "ONDEMAND")
                        .param("idempotencyKey", key))
                .andExpect(status().isUnprocessableContent()).andReturn().getResponse().getContentAsString());
        assertThat(onDemand.select("#run-confirm-error").text()).contains("Potwierdź wyższy koszt");
        assertThat(onDemand.select("input[name=queue][value=ONDEMAND]").hasAttr("checked")).isTrue();

        var badKey = Jsoup.parseBodyFragment(mvc.perform(start("x")).andExpect(status().isUnprocessableContent())
                .andReturn().getResponse().getContentAsString());
        assertThat(badKey.select("[role=alert]").text()).contains("Formularz wygasł");
    }

    @Test
    void startIsIdempotentAndASecondRunIsAConflict() throws Exception {
        String key = UUID.randomUUID().toString();
        String location = mvc.perform(start(key)).andExpect(status().isOk()).andReturn().getResponse()
                .getHeader("HX-Redirect");
        assertThat(location).matches("/admin/runs/[0-9]+");
        assertThat(mvc.perform(start(key)).andReturn().getResponse().getHeader("HX-Redirect")).isEqualTo(location);

        var conflict = Jsoup.parseBodyFragment(mvc.perform(start(UUID.randomUUID().toString()))
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString());
        assertThat(conflict.select("[role=alert]").text()).contains("Uruchomienie już trwa.");

        var form = html(get("/admin/runs/new"), 200);
        assertThat(form.select("[data-precondition=NO_ACTIVE_RUN] .badge--danger")).hasSize(1);
        assertThat(form.select("#run-form button[type=submit]").hasAttr("disabled")).isTrue();
    }

    @Test
    void demoRunReachesTheDecisionWithoutChunkRetry() throws Exception {
        String location = mvc.perform(start(UUID.randomUUID().toString())).andReturn().getResponse()
                .getHeader("HX-Redirect");

        String state = "";
        for (int i = 0; i < 40 && !"AWAITING_DECISION".equals(state); i++) {
            state = Jsoup.parseBodyFragment(mvc.perform(get(location + "/fragments/status").queryParam("v", "0")
                            .header("HX-Request", "true")).andExpect(status().isOk()).andReturn().getResponse()
                    .getContentAsString()).select("#run-status").attr("data-status");
        }

        assertThat(state).as("ponowienia porcji nie ma w UI, więc demo nie może go wymagać")
                .isEqualTo("AWAITING_DECISION");
        assertThat(html(get("/admin/models/v3"), 200).select("a[data-dialog-open=promote-dialog]")).hasSize(1);
    }

    @Test
    void jobsLinkFromOverviewAlertsLeadsToTheRunPage() throws Exception {
        mvc.perform(get("/admin/runs/1/jobs")).andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "/admin/runs/1"));
    }

    @Test
    void runPagePollsStepsWithStateVersionAndStopsAfterCancel() throws Exception {
        String location = mvc.perform(start(UUID.randomUUID().toString())).andReturn().getResponse()
                .getHeader("HX-Redirect");
        long id = Long.parseLong(location.substring(location.lastIndexOf('/') + 1));

        var page = html(get(location), 200);
        var status = page.selectFirst("#run-status");
        assertThat(status.attr("hx-trigger")).isEqualTo("every 3s");
        String hxGet = status.attr("hx-get");
        assertThat(hxGet).startsWith("/admin/runs/" + id + "/fragments/status?v=");
        assertThat(page.select("#run-status li[data-step]").eachAttr("data-step"))
                .containsExactly("VALIDATE", "GENERATE", "EXTRACT", "TRAIN", "EVALUATE", "DECIDE");
        assertThat(page.select("dialog#cancel-dialog button[autofocus]").text()).isEqualTo("Anuluj");

        String version = hxGet.substring(hxGet.indexOf("v=") + 2);
        mvc.perform(get("/admin/runs/" + id + "/fragments/status").queryParam("v", version)
                        .header("HX-Request", "true"))
                .andExpect(status().is(org.hamcrest.Matchers.oneOf(200, 204)))
                .andExpect(header().string("Vary", "HX-Request"));
        mvc.perform(get("/admin/runs/" + id + "/fragments/status").queryParam("v", "0").header("HX-Request", "true"))
                .andExpect(status().isOk());
        mvc.perform(get("/admin/runs/" + id + "/fragments/status")).andExpect(status().isSeeOther());

        mvc.perform(post("/admin/runs/" + id + "/cancel")).andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "/admin/runs/" + id));
        var done = mvc.perform(get("/admin/runs/" + id + "/fragments/status").queryParam("v", version)
                .header("HX-Request", "true")).andExpect(status().is(286)).andReturn().getResponse();
        var fragment = Jsoup.parseBodyFragment(done.getContentAsString()).selectFirst("#run-status");
        assertThat(fragment.attr("data-status")).isEqualTo("CANCELLED");
        assertThat(fragment.hasAttr("hx-trigger")).isFalse();
        assertThat(html(get(location), 200).select("dialog#cancel-dialog")).isEmpty();

        mvc.perform(post("/admin/runs/" + id + "/cancel")).andExpect(status().isConflict());
        mvc.perform(get("/admin/runs/999")).andExpect(status().isNotFound());
    }
}
