package detector.admin.web.samples;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.application.port.BulkAction;
import detector.admin.application.port.NewSample;
import detector.admin.application.port.Pageable;
import detector.admin.application.port.RejectDecision;
import detector.admin.application.port.SampleFilter;
import detector.admin.application.port.SamplePort;
import detector.admin.application.port.Upload;
import detector.admin.application.port.ValidationException;
import detector.admin.application.view.BulkResult;
import detector.admin.application.view.ImportReport;
import detector.admin.application.view.PageOf;
import detector.admin.application.view.SampleDetail;
import detector.admin.application.view.SampleRow;
import detector.admin.web.PanelWebTest;
import detector.admin.web.ui.LayoutAdvice;
import detector.admin.web.ui.Texts;
import detector.admin.web.ui.UiProperties;
import java.util.List;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.ModelAndView;

/**
 * Kody błędów z realizacji R03 (#88/#89), w tym takie, których atrapy nie generują: {@code text:ENCODING},
 * duplikat z linkiem, {@code TEST_SET_DUPLICATE} oraz nazwa pola w raporcie importu.
 */
@WebMvcTest({SamplesController.class, SampleImportController.class})
@PanelWebTest
@Import(SampleErrorCodesTest.Stub.class)
class SampleErrorCodesTest {

    /** Port, który zawsze odrzuca dodanie wskazanym naruszeniem i zwraca stały raport importu. */
    @TestConfiguration
    static class Stub {
        static ValidationException next;

        @Bean
        SamplePort samplePort() {
            return new SamplePort() {
                @Override
                public PageOf<SampleRow> page(SampleFilter filter, Pageable pageable) {
                    return new PageOf<>(List.of(), 0, pageable.size(), 0, pageable.sort());
                }

                @Override
                public SampleDetail detail(long id) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public long add(NewSample sample) {
                    throw next;
                }

                @Override
                public ImportReport importFile(Upload file) {
                    return new ImportReport(file.filename(), 6, List.of(31L), List.of(
                            new ImportReport.ImportIssue(2, "text", "TEST_SET_DUPLICATE", 7L),
                            new ImportReport.ImportIssue(3, "text", "ENCODING", null),
                            new ImportReport.ImportIssue(4, "note", "TOO_LONG", null),
                            new ImportReport.ImportIssue(5, "text", "TOO_LONG", null),
                            new ImportReport.ImportIssue(6, "newField", "NEW_CODE", null)));
                }

                @Override
                public void approve(long id) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public void reject(long id, RejectDecision decision) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public BulkResult bulk(BulkAction action, List<Long> ids) {
                    throw new UnsupportedOperationException();
                }
            };
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    Texts texts;

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "text|ENCODING||#sample-text-error|Tekst zawiera uszkodzone znaki",
            "domain|UNKNOWN||#sample-domain-error|Nie ma aktywnej domeny o tym kodzie.",
            "text|DUPLICATE|/admin/samples/7|#sample-text-error|Taki tekst jest już w bazie próbek.",
            "text|NEW_CODE||#sample-text-error|Pole text: NEW_CODE"})
    void addErrorsFromR03HaveMessagesAtTheField(String field, String code, String href, String selector,
                                                String message) throws Exception {
        Stub.next = href == null ? ValidationException.of(field, code) : ValidationException.withLink(field, code, href);

        var doc = Jsoup.parse(mvc.perform(post("/admin/samples").param("text", "Tekst testowy").param("domain", "x"))
                .andExpect(status().isUnprocessableContent()).andReturn().getResponse().getContentAsString());

        assertThat(doc.select(selector).text()).contains(message);
        if (href != null) {
            assertThat(doc.select(selector + " a").attr("href")).as("link panelu z numeru próbki")
                    .isEqualTo("/admin/samples/7");
        }
    }

    @Test
    void importReportMarksTestSetDuplicates() throws Exception {
        var file = new MockMultipartFile("file", "p.jsonl", "application/x-ndjson", "{}\n{}\n{}\n".getBytes());
        var doc = Jsoup.parse(mvc.perform(multipart("/admin/samples/import").file(file)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        var rows = doc.select("tbody tr");
        assertThat(rows.get(0).attr("data-issue-code")).isEqualTo("TEST_SET_DUPLICATE");
        assertThat(rows.get(0).text()).contains("⚠", "Duplikat próbki ze zbioru testowego");
        assertThat(rows.get(0).select("a").attr("href")).isEqualTo("/admin/samples/7");
        assertThat(rows.get(1).text()).contains("text (treść)", "Tekst zawiera uszkodzone znaki");
        assertThat(rows.get(2).text()).contains("note (notatka)", "Najwyżej 500 znaków.");
        assertThat(rows.get(3).text()).contains("text (treść)", "Tekst jest dłuższy niż 20 000 znaków.");
        assertThat(rows.get(4).text()).as("nieznane pole i kod").contains("newField", "(kod NEW_CODE)");
        assertThat(doc.select("a[href=/admin/samples/31]")).hasSize(1);
    }

    @Test
    void tooLargeUploadRendersTheImportPageWith413() {
        var request = new MockHttpServletRequest("POST", "/admin/samples/import");
        var advice = new SampleImportController.TooLargeAdvice(texts,
                new LayoutAdvice(texts, new UiProperties("DEV")));

        ModelAndView mav = advice.tooLarge(request);

        assertThat(mav.getStatus().value()).isEqualTo(413);
        assertThat(mav.getViewName()).isEqualTo("samples/import");
        assertThat(((ImportView) mav.getModel().get("importView")).fileError()).isEqualTo("Plik ma więcej niż 5 MB.");
        assertThat(mav.getModel()).containsKey("layout");

        request.addHeader("HX-Request", "true");
        assertThat(advice.tooLarge(request).getViewName()).isEqualTo("samples/importSection");
    }

    @Test
    void portLinksBecomePanelLinksOnlyForSamplePaths() {
        assertThat(SampleLinks.fromPortHref("/samples/12")).as("postać sprzed #114").isNull();
        assertThat(SampleLinks.fromPortHref("/admin/samples/12")).isEqualTo("/admin/samples/12");
        assertThat(SampleLinks.fromPortHref("https://example.org/samples/12")).isNull();
        assertThat(SampleLinks.fromPortHref("/samples/12/../../x")).isNull();
        assertThat(SampleLinks.fromPortHref(null)).isNull();
    }
}
