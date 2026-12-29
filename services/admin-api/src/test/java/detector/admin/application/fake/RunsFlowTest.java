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

    private String pollUntil(String location, String wanted) throws Exception {
        String state = "";
        for (int i = 0; i < 40 && !wanted.equals(state); i++) {
            state = Jsoup.parseBodyFragment(mvc.perform(get(location + "/fragments/status").queryParam("v", "0")
                            .header("HX-Request", "true")).andExpect(status().isOk()).andReturn().getResponse()
                    .getContentAsString()).select("#run-status").attr("data-status");
        }
        return state;
    }

    @Test
    void failedChunkIsRetriedFromTheJobListAndTheRunReachesTheDecision() throws Exception {
        String location = mvc.perform(start(UUID.randomUUID().toString())).andReturn().getResponse()
                .getHeader("HX-Redirect");
        assertThat(pollUntil(location, "GENERATING")).isEqualTo("GENERATING");

        assertThat(html(get("/admin"), 200).select("a[href=" + location + "/jobs]"))
                .as("alert o nieudanej porcji prowadzi do listy zadań").isNotEmpty();
        var jobs = html(get(location + "/jobs"), 200);
        assertThat(jobs.select("tr[data-state=FAILED]")).hasSize(1);
        assertThat(jobs.select("tr[data-state=FAILED]").text()).contains("Generacja", "3 / 4", "nieudane",
                "Host EC2 (Spot) zatrzymany");
        assertThat(jobs.select("#retry-chunks").attr("href")).isEqualTo(location + "/chunks/retry/confirm");
        assertThat(jobs.select("dialog#retry-dialog form").attr("action")).isEqualTo(location + "/chunks/retry");
        assertThat(jobs.select("#run-jobs dialog")).as("okno poza odświeżanym fragmentem").isEmpty();
        assertThat(html(get(location + "/chunks/retry/confirm"), 200).select("#retry-form")).hasSize(1);

        mvc.perform(post(location + "/chunks/retry").header("HX-Request", "true")).andExpect(status().isOk())
                .andExpect(header().string("HX-Redirect", location + "/jobs"));
        var again = Jsoup.parseBodyFragment(mvc.perform(post(location + "/chunks/retry").header("HX-Request", "true"))
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString());
        assertThat(again.select("#retry-form [role=alert]").text()).contains("nie ma już nieudanych porcji");
        assertThat(html(post(location + "/chunks/retry"), 409).select("h1").text()).contains("Ponowienie porcji");
        assertThat(html(get(location + "/jobs"), 200).select("#retry-chunks, tr[data-state=FAILED]")).isEmpty();

        assertThat(pollUntil(location, "AWAITING_DECISION")).isEqualTo("AWAITING_DECISION");
        assertThat(html(get("/admin/models/v3"), 200).select("a[data-dialog-open=promote-dialog]")).hasSize(1);
    }

    @Test
    void jobListPollsWithAContentVersionAndStopsAfterTheRunEnds() throws Exception {
        String location = mvc.perform(start(UUID.randomUUID().toString())).andReturn().getResponse()
                .getHeader("HX-Redirect");
        String fragment = location + "/fragments/jobs";
        pollUntil(location, "GENERATING");

        var section = html(get(location + "/jobs"), 200).selectFirst("#run-jobs");
        assertThat(section.attr("hx-trigger")).isEqualTo("every 5s");
        assertThat(section.attr("hx-get")).startsWith(fragment + "?v=");
        String version = section.attr("hx-get").replaceAll(".*v=", "");
        mvc.perform(get(fragment).queryParam("v", version).header("HX-Request", "true"))
                .andExpect(status().isNoContent()).andExpect(header().string("Vary", "HX-Request"));
        mvc.perform(get(fragment)).andExpect(status().isSeeOther())
                .andExpect(header().string("Location", location + "/jobs"));

        assertThat(html(get(location + "/cancel/confirm"), 200).select("#cancel-form")).hasSize(1);
        mvc.perform(post(location + "/cancel")).andExpect(status().isSeeOther());
        var last = Jsoup.parseBodyFragment(mvc.perform(get(fragment).queryParam("v", version)
                .header("HX-Request", "true")).andExpect(status().is(286)).andReturn().getResponse()
                .getContentAsString()).selectFirst("#run-jobs");
        assertThat(last.hasAttr("hx-get")).isFalse();
        assertThat(html(get(location + "/jobs"), 200).select("dialog")).isEmpty();

        var conflict = Jsoup.parseBodyFragment(mvc.perform(post(location + "/cancel").header("HX-Request", "true"))
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString());
        assertThat(conflict.select("#cancel-form [role=alert]").text()).contains("nie można już anulować");
        mvc.perform(get("/admin/runs/999/jobs")).andExpect(status().isNotFound());
        mvc.perform(get("/admin/runs/999/cancel/confirm")).andExpect(status().isNotFound());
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
