package detector.admin.application.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.application.view.ModelStatus;
import detector.admin.web.SignedInAdmin;
import java.util.UUID;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Akcje na modelach od formularza do wyniku, na prawdziwych atrapach w profilu {@code fake,demo} (bez bazy):
 * promocja z potwierdzeniem wersji, postęp 200 → 286, idempotencja, konflikt championa, nieudane przywrócenie
 * (champion bez zmian), odrzucenie z powodem z listy. Każdy test na świeżym stanie atrap.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"fake", "demo"})
@SignedInAdmin
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ModelActionsFlowTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    FakeAdminState state;

    @BeforeEach
    void challengerAwaitsDecision() {
        synchronized (state) {
            var v3 = new FakeModel("v3", ModelStatus.CHALLENGER, state.now(), null,
                    FakeDemoData.report("v2", "v3", true));
            v3.rocAuc = 0.934;
            v3.fprAtAiMin = 0.041;
            v3.lambdaVersion = null;
            state.models.put("v3", v3);
            state.bump();
        }
    }

    private Document page(String path) throws Exception {
        return Jsoup.parse(mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString());
    }

    private ResultActions promote(String confirm, String expected, String key) throws Exception {
        return mvc.perform(post("/admin/models/v3/promote").header("HX-Request", "true")
                .param("confirmVersion", confirm).param("expectedChampion", expected).param("idempotencyKey", key));
    }

    private Document poll(long id, int status) throws Exception {
        return Jsoup.parseBodyFragment(mvc.perform(get("/admin/promotions/" + id + "/fragments/status")
                        .header("HX-Request", "true"))
                .andExpect(status().is(status))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString());
    }

    @Test
    void promotionFromDialogToNewChampion() throws Exception {
        var detail = page("/admin/models/v3");
        var form = detail.selectFirst("dialog#promote-dialog form#promote-form");
        assertThat(form.attr("hx-post")).isEqualTo("/admin/models/v3/promote");
        assertThat(detail.select("a[data-dialog-open=promote-dialog]").attr("href"))
                .isEqualTo("/admin/models/v3/promote/confirm");
        String key = form.select("input[name=idempotencyKey]").val();
        assertThat(UUID.fromString(key)).isNotNull();
        assertThat(form.select("input[name=expectedChampion]").val()).isEqualTo("v2");
        assertThat(detail.select("dialog#reject-dialog")).hasSize(1);
        assertThat(detail.select("dialog#rollback-dialog")).isEmpty();

        // Zła wersja: 422 i formularz z błędem przy polu, ten sam klucz.
        var mismatch = Jsoup.parseBodyFragment(promote("3", "v2", key).andExpect(status().isUnprocessableContent())
                .andReturn().getResponse().getContentAsString());
        assertThat(mismatch.select("#promote-form-confirmVersion").attr("aria-invalid")).isEqualTo("true");
        assertThat(mismatch.select("#promote-form-confirmVersion-error").text())
                .contains("Wpisana wersja nie zgadza się z promowanym modelem.");
        assertThat(mismatch.select("input[name=idempotencyKey]").val()).isEqualTo(key);
        assertThat(mismatch.select("#promote-form-confirmVersion").val()).isEqualTo("3");

        // Poprawna wersja: HX-Redirect do postępu; powtórzenie z tym samym kluczem prowadzi do tej samej procedury.
        String location = promote("v3", "v2", key).andExpect(status().isOk())
                .andReturn().getResponse().getHeader("HX-Redirect");
        assertThat(location).matches("/admin/promotions/[0-9]+");
        assertThat(promote("v3", "v2", key).andReturn().getResponse().getHeader("HX-Redirect")).isEqualTo(location);
        long id = Long.parseLong(location.substring(location.lastIndexOf('/') + 1));

        var progress = page(location);
        assertThat(progress.select("h1").text()).isEqualTo("Promocja modelu v3");
        assertThat(progress.select("#promotion-status").attr("hx-trigger")).isEqualTo("every 2s");
        assertThat(progress.select(".wait-line")).hasSize(1);
        assertThat(progress.select("#promotion-status p").first().text())
                .as("czas od startu w zegarze atrap, nie systemowym").matches("Trwa [0-9]+ s\\..*");
        assertThat(progress.select("main [aria-current]")).as("bez wskazywania bieżącego etapu").isEmpty();

        Document last = null;
        for (int i = 0; i < 20; i++) {
            var response = mvc.perform(get("/admin/promotions/" + id + "/fragments/status")
                    .header("HX-Request", "true")).andReturn().getResponse();
            last = Jsoup.parseBodyFragment(response.getContentAsString());
            if (response.getStatus() == 286) {
                break;
            }
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(last.select("#promotion-status").attr("data-status")).isEqualTo("RUNNING");
        }
        assertThat(last.select("#promotion-status").attr("data-status")).isEqualTo("DONE");
        assertThat(last.select("#promotion-status").hasAttr("hx-trigger")).as("koniec pollingu").isFalse();
        assertThat(last.text()).contains("Championem jest teraz model v3.");
        assertThat(page("/admin/models").select("tbody tr").first().text()).contains("v3", "Champion");
    }

    @Test
    void changedChampionIsAConflictShownInTheForm() throws Exception {
        var conflict = Jsoup.parseBodyFragment(promote("v3", "v1", UUID.randomUUID().toString())
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString());

        assertThat(conflict.select("#promote-form [role=alert]").text()).contains("Champion się zmienił.");
    }

    @Test
    void tamperedKeyIsRejectedWithAFreshOne() throws Exception {
        var response = Jsoup.parseBodyFragment(promote("v3", "v2", "nie-uuid")
                .andExpect(status().isUnprocessableContent()).andReturn().getResponse().getContentAsString());

        assertThat(response.select("[role=alert]").text()).contains("Formularz wygasł");
        assertThat(UUID.fromString(response.select("input[name=idempotencyKey]").val())).isNotNull();
    }

    @Test
    void failedRollbackLeavesTheChampionAndStopsPolling() throws Exception {
        var v1 = page("/admin/models/v1");
        var form = v1.selectFirst("dialog#rollback-dialog form");
        assertThat(form.select("button[autofocus]").text()).isEqualTo("Anuluj");
        assertThat(form.text()).contains("Dłuższe rozgrzewanie", "Model v1 był championem do");
        assertThat(form.select("time").attr("datetime")).isNotBlank();

        String location = mvc.perform(post("/admin/models/rollback").param("target", "v1")
                        .param("idempotencyKey", form.select("input[name=idempotencyKey]").val()))
                .andExpect(status().isSeeOther()).andReturn().getResponse().getHeader("Location");
        long id = Long.parseLong(location.substring(location.lastIndexOf('/') + 1));

        var refused = Jsoup.parseBodyFragment(mvc.perform(post("/admin/models/rollback").header("HX-Request", "true")
                        .param("target", "v1").param("idempotencyKey", java.util.UUID.randomUUID().toString()))
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString());
        assertThat(refused.text()).as("data okresu championa zostaje po błędzie")
                .contains("Model v1 był championem do").doesNotContain("nie ma zapisanej daty");

        Document last = null;
        for (int i = 0; i < 20; i++) {
            var response = mvc.perform(get("/admin/promotions/" + id + "/fragments/status")
                    .header("HX-Request", "true")).andReturn().getResponse();
            last = Jsoup.parseBodyFragment(response.getContentAsString());
            if (response.getStatus() == 286) {
                break;
            }
        }
        assertThat(last.select("#promotion-status").attr("data-status")).isEqualTo("FAILED");
        assertThat(last.select("[role=alert]").text()).contains("Test dymny wersji Lambdy 11 nie przeszedł",
                "Champion bez zmian: model v2.");
    }

    @Test
    void rejectionComposesReasonAndRedirectsToTheModel() throws Exception {
        var detail = page("/admin/models/v3");
        String key = detail.select("#reject-form input[name=idempotencyKey]").val();
        assertThat(detail.select("#reject-form select[name=reasonCode] option").eachAttr("value"))
                .containsExactly("", "WORSE_SLICE", "CALIBRATION", "DATA_QUALITY", "FEATURE_SCHEMA", "OTHER");

        var missing = Jsoup.parseBodyFragment(mvc.perform(post("/admin/models/v3/reject").header("HX-Request", "true")
                        .param("reasonCode", "OTHER").param("description", " ").param("idempotencyKey", key))
                .andExpect(status().isUnprocessableContent()).andReturn().getResponse().getContentAsString());
        assertThat(missing.select("#reject-form-description-error").text()).contains("wybrano „Inny powód”");
        assertThat(missing.select("option[value=OTHER]").hasAttr("selected")).isTrue();

        mvc.perform(post("/admin/models/v3/reject").param("reasonCode", "WORSE_SLICE")
                        .param("description", "domena blog").param("idempotencyKey", key))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "/admin/models/v3?done=rejected"));

        var after = page("/admin/models/v3?done=rejected");
        assertThat(after.select("[role=status]").text()).contains("Challenger v3 odrzucony.");
        assertThat(after.select(".badge--danger").first().text()).isEqualTo("✗Odrzucony");
        assertThat(after.select("#actions")).as("odrzucony model nie ma akcji").isEmpty();
        var audit = page("/admin/audit?action=MODEL_REJECTED");
        assertThat(audit.select("#audit tbody tr")).hasSize(1);
    }

    @Test
    void confirmationPagesWorkWithoutJavaScript() throws Exception {
        var promote = page("/admin/models/v3/promote/confirm");
        assertThat(promote.select("h1").text()).isEqualTo("Promocja modelu v3");
        assertThat(promote.select("form#promote-form a.btn--secondary").attr("href")).isEqualTo("/admin/models/v3");

        var reject = page("/admin/models/v3/reject/confirm");
        assertThat(reject.select("form#reject-form")).hasSize(1);
        var rollback = page("/admin/models/rollback/confirm?target=v1");
        assertThat(rollback.select("form#rollback-form input[name=target]").val()).isEqualTo("v1");

        mvc.perform(get("/admin/models/v2/promote/confirm")).andExpect(status().isConflict());
        mvc.perform(get("/admin/models/rollback/confirm?target=v3")).andExpect(status().isConflict());
        mvc.perform(get("/admin/models/v2/reject/confirm")).andExpect(status().isConflict());
        mvc.perform(get("/admin/models/rollback/confirm?target=x")).andExpect(status().isNotFound());

        // Błąd bez htmx wraca jako strona potwierdzenia z kodem 422.
        var page = Jsoup.parse(mvc.perform(post("/admin/models/v3/promote").param("confirmVersion", "v2")
                        .param("expectedChampion", "v2").param("idempotencyKey", UUID.randomUUID().toString()))
                .andExpect(status().isUnprocessableContent()).andReturn().getResponse().getContentAsString());
        assertThat(page.select("h1").text()).isEqualTo("Promocja modelu v3");
    }

    @Test
    void statusFragmentWithoutHtmxGoesToThePage() throws Exception {
        mvc.perform(get("/admin/promotions/1/fragments/status")).andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "/admin/promotions/1"));
        mvc.perform(get("/admin/promotions/999")).andExpect(status().isNotFound());
    }
}
