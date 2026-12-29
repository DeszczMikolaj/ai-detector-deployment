package detector.admin.application.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.application.port.Upload;
import detector.admin.web.SignedInAdmin;
import jakarta.servlet.MultipartConfigElement;
import java.nio.charset.StandardCharsets;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

/**
 * Próbki od kolejki do decyzji na prawdziwych atrapach ({@code fake,demo}): filtry w URL, szuflada z treścią (i tylko
 * ona), dodanie z duplikatem, decyzje, akcje zbiorcze, import JSON Lines z raportem. Treść próbki nigdy w logach.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"fake", "demo"})
@SignedInAdmin
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@ExtendWith(OutputCaptureExtension.class)
class SamplesFlowTest {

    static final String PENDING_TEXT = "Mieszkańcy osiedla zebrali podpisy pod petycją";

    @Autowired
    MockMvc mvc;

    @Autowired
    MultipartConfigElement multipart;

    private Document html(RequestBuilder request, int status) throws Exception {
        return Jsoup.parse(mvc.perform(request).andExpect(status().is(status)).andReturn().getResponse()
                .getContentAsString());
    }

    @Test
    void queueShowsRowsWithoutTextAndFiltersFromTheUrl() throws Exception {
        var all = html(get("/admin/samples"), 200);
        assertThat(all.select("#samples tbody tr")).hasSizeGreaterThanOrEqualTo(10);
        assertThat(all.text()).as("treść próbek tylko w szczegółach").doesNotContain(PENDING_TEXT);
        assertThat(all.select("nav a[aria-current=page]").text()).isEqualTo("Próbki");

        var pending = html(get("/admin/samples").queryParam("status", "PENDING"), 200);
        assertThat(pending.select("#samples tbody tr")).hasSize(2);
        assertThat(pending.select("#samples tbody input[name=ids]")).hasSize(2);
        assertThat(pending.select("#samples-status option[selected]").val()).isEqualTo("PENDING");
        assertThat(pending.select("#samples tbody tr").first().select(".badge--warn").first().text())
                .isEqualTo("◌Czeka");

        var blog = html(get("/admin/samples").queryParam("domain", "blog").queryParam("sort", "oldest"), 200);
        assertThat(blog.select("#samples tbody tr code").eachText()).containsOnly("blog");

        var fragment = mvc.perform(get("/admin/samples").header("HX-Request", "true")).andReturn().getResponse();
        assertThat(fragment.getContentAsString()).doesNotContain("<html").contains("id=\"samples\"");
        assertThat(fragment.getHeader("Vary")).isEqualTo("HX-Request");
    }

    @Test
    void invalidFilterInTheUrlIsUnprocessable() throws Exception {
        var doc = html(get("/admin/samples").queryParam("status", "USED").queryParam("domain", "Blog!"), 422);

        assertThat(doc.text()).contains("Nieznany status w adresie.", "Kod domeny: małe litery");
        assertThat(doc.select("#samples-domain").attr("aria-invalid")).isEqualTo("true");
        html(get("/admin/samples").queryParam("sort", "text"), 422);
        html(get("/admin/samples").queryParam("page", "-2"), 422);
    }

    @Test
    void drawerShowsTextAndDecisionsRefreshTheQueue() throws Exception {
        var drawer = Jsoup.parseBodyFragment(mvc.perform(get("/admin/samples/8").header("HX-Request", "true"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(drawer.select("#sample-detail-title").text()).isEqualTo("Próbka #8");
        assertThat(drawer.select(".prose-read").text()).contains(PENDING_TEXT);
        assertThat(drawer.select("#sample-detail-title").hasAttr("data-autofocus")).isTrue();
        assertThat(drawer.text()).contains("Licencja", "—");

        var approved = mvc.perform(post("/admin/samples/8/approve").header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(header().string("HX-Trigger", "samples-changed"))
                .andReturn().getResponse().getContentAsString();
        assertThat(Jsoup.parseBodyFragment(approved).select("[role=status]").text())
                .contains("Próbka #8 zatwierdzona.");

        mvc.perform(post("/admin/samples/8/approve").header("HX-Request", "true")).andExpect(status().isConflict());
    }

    @Test
    void rejectionNeedsAReasonAndACommentForOther() throws Exception {
        var missing = Jsoup.parseBodyFragment(mvc.perform(post("/admin/samples/9/reject").header("HX-Request", "true")
                        .param("reason", "OTHER").param("comment", " "))
                .andExpect(status().isUnprocessableContent()).andReturn().getResponse().getContentAsString());
        assertThat(missing.select("#sample-reject-comment-error").text())
                .contains("Dla „Inny powód” komentarz jest wymagany.");
        assertThat(missing.select("#sample-reject-reason option[selected]").val()).isEqualTo("OTHER");

        html(post("/admin/samples/9/reject").param("reason", "BOGUS"), 422);

        mvc.perform(post("/admin/samples/9/reject").param("reason", "LOOKS_AI"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "/admin/samples/9?done=rejected"));
        var page = html(get("/admin/samples/9?done=rejected"), 200);
        assertThat(page.text()).contains("Próbka #9 odrzucona.", "Odrzucona: Wygląda na tekst AI");
        assertThat(page.select("form[action$=approve]")).isEmpty();
    }

    @Test
    void addingSampleWithDuplicateLinkAndNothingInTheLogs(CapturedOutput output) throws Exception {
        String secret = "Tajny tekst próbki do testu logów, którego nie wolno zapisać nigdzie poza bazą.";
        var empty = html(post("/admin/samples").param("text", "  "), 422);
        assertThat(empty.select("#sample-text-error").text()).contains("Wklej tekst próbki.");

        var badDomain = html(post("/admin/samples").param("text", secret).param("domain", "Zła Domena"), 422);
        assertThat(badDomain.select("#sample-domain-error").text()).contains("Kod domeny");
        assertThat(badDomain.select("#sample-text").text()).as("tekst wraca do pola").isEqualTo(secret);

        String created = mvc.perform(post("/admin/samples").header("HX-Request", "true").param("text", secret)
                        .param("domain", "blog"))
                .andExpect(status().isOk()).andReturn().getResponse().getHeader("HX-Redirect");
        assertThat(created).matches("/admin/samples/[0-9]+\\?done=added");

        var duplicate = Jsoup.parseBodyFragment(mvc.perform(post("/admin/samples").header("HX-Request", "true")
                        .param("text", secret))
                .andExpect(status().isUnprocessableContent()).andReturn().getResponse().getContentAsString());
        assertThat(duplicate.select("#sample-text-error").text()).contains("Taki tekst jest już w bazie próbek.");
        assertThat(duplicate.select("#sample-text-error a").attr("href"))
                .isEqualTo(created.substring(0, created.indexOf('?')));

        assertThat(output.getAll()).as("treść próbki nie trafia do logów").doesNotContain(secret)
                .doesNotContain("Tajny tekst");
    }

    @Test
    void bulkActionsReportWhatHappened() throws Exception {
        var none = html(post("/admin/samples/bulk").param("action", "approve"), 422);
        assertThat(none.text()).contains("Zaznacz co najmniej jedną próbkę.");

        var noReason = html(post("/admin/samples/bulk").param("action", "reject").param("ids", "8"), 422);
        assertThat(noReason.text()).contains("Wybierz powód odrzucenia.");
        assertThat(noReason.select("input[name=ids][checked]").eachAttr("value")).as("zaznaczenie zostaje")
                .containsExactly("8");
        assertThat(noReason.select("#samples-bulk-action option[selected]").val()).isEqualTo("reject");
        var reason = noReason.selectFirst("#samples-bulk-reason");
        assertThat(reason.attr("aria-invalid")).isEqualTo("true");
        assertThat(noReason.select("#" + reason.attr("aria-describedby")).text()).contains("Wybierz powód odrzucenia.");

        var noComment = html(post("/admin/samples/bulk").param("action", "reject").param("ids", "8")
                .param("reason", "OTHER").param("comment", " "), 422);
        assertThat(noComment.select("#samples-bulk-reason option[selected]").val()).isEqualTo("OTHER");
        assertThat(noComment.select("#samples-bulk-comment").attr("aria-invalid")).isEqualTo("true");
        assertThat(noComment.select("input[name=ids][checked]").eachAttr("value")).containsExactly("8");

        var done = html(post("/admin/samples/bulk").param("action", "approve").param("ids", "8", "1")
                .param("status", "PENDING"), 200);
        assertThat(done.select("[role=status]").text()).contains("Zatwierdzone: 1, pominięte: 1.");
        assertThat(done.select("#samples ul li").text()).contains("#1", "nie czeka już na decyzję");
        assertThat(done.select("#samples tbody tr")).as("kolejka czytana od nowa z filtrem").hasSize(1);
        assertThat(done.select("input[name=ids][checked]")).isEmpty();
    }

    @Test
    void uploadedFilesNeverReachTheTemporaryDirectory() {
        assertThat((long) multipart.getFileSizeThreshold()).as("plik mieści się w progu pamięci")
                .isGreaterThan(multipart.getMaxFileSize());
        assertThat(multipart.getMaxFileSize()).isEqualTo(Upload.MAX_BYTES);
    }

    @Test
    void queueKeepsItsPageAfterADecisionAndSkipsAPageThatNoLongerExists() throws Exception {
        StringBuilder jsonl = new StringBuilder();
        for (int i = 0; i < 30; i++) {
            jsonl.append("{\"text\": \"Próbka do stronicowania numer ").append(i).append(".\"}\n");
        }
        html(multipart("/admin/samples/import").file(new MockMultipartFile("file", "p.jsonl",
                "application/x-ndjson", jsonl.toString().getBytes(StandardCharsets.UTF_8))), 200);

        var second = html(get("/admin/samples").queryParam("page", "1"), 200);
        assertThat(second.select("#samples").attr("hx-get")).isEqualTo("/admin/samples?page=1");
        assertThat(html(get("/admin/samples"), 200).select("#samples").attr("hx-get")).isEqualTo("/admin/samples");

        var beyond = html(get("/admin/samples").queryParam("page", "7"), 200);
        assertThat(beyond.select("#samples tbody tr")).isNotEmpty();
        assertThat(beyond.select("#samples").attr("hx-get")).isEqualTo("/admin/samples?page=1");
    }

    @Test
    void importReportsCreatedDuplicatesAndInvalidRecords() throws Exception {
        String jsonl = """
                {"text": "Nowa próbka z importu, napisana przez człowieka.", "domain": "blog"}
                {"text": "Trzeci dzień deszczu, a kot nadal patrzy na mnie tak, jakbym to ja odpowiadała za pogodę."}

                ["to nie obiekt"]
                {"text": ""}
                """;
        var file = new MockMultipartFile("file", "probki.jsonl", "application/x-ndjson",
                jsonl.getBytes(StandardCharsets.UTF_8));
        var report = html(multipart("/admin/samples/import").file(file), 200);

        assertThat(report.select("#sample-import [role=status]").text())
                .isEqualTo("Rekordy: 4, przyjęte: 1, odrzucone: 3.");
        var issues = report.select("tbody tr");
        assertThat(issues.eachAttr("data-issue-code")).containsExactly("EXACT_DUPLICATE", "INVALID_RECORD",
                "REQUIRED");
        assertThat(issues.get(0).select("a").attr("href")).isEqualTo("/admin/samples/9");
        assertThat(issues.get(0).text()).contains("Duplikat istniejącej próbki.");

        var empty = new MockMultipartFile("file", "pusty.jsonl", "application/x-ndjson", new byte[0]);
        assertThat(html(multipart("/admin/samples/import").file(empty), 422).select("#sample-import-error").text())
                .contains("Plik jest pusty.");
        var broken = new MockMultipartFile("file", "zly.jsonl", "application/x-ndjson",
                new byte[] {(byte) 0xC3, (byte) 0x28, 0x0A});
        html(multipart("/admin/samples/import").file(broken), 422);
        html(multipart("/admin/samples/import"), 422);
        assertThat(html(get("/admin/samples/import"), 200).select("input[type=file]").attr("accept"))
                .contains(".jsonl");
    }
}
