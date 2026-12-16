package detector.admin.web.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.application.port.AuditFilter;
import detector.admin.application.port.AuditPort;
import detector.admin.application.port.Pageable;
import detector.admin.application.view.AuditEntry;
import detector.admin.application.view.PageOf;
import detector.admin.web.ui.Texts;
import gg.jte.springframework.boot.autoconfigure.JteAutoConfiguration;
import gg.jte.springframework.boot.autoconfigure.ServletJteAutoConfiguration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Dziennik audytu: filtr w URL, stronicowanie od najnowszych, htmx tylko sekcją, błędy filtra 422 przy polu. */
@WebMvcTest(AuditController.class)
@Import({Texts.class, AuditControllerTest.Stub.class})
@ImportAutoConfiguration({JteAutoConfiguration.class, ServletJteAutoConfiguration.class,
        MessageSourceAutoConfiguration.class})
class AuditControllerTest {

    static final OffsetDateTime T0 = OffsetDateTime.parse("2026-12-14T08:00:00Z");

    /** Port zapisujący wywołania; {@code total} wpisów, strona wycinana z wygenerowanej listy. */
    @TestConfiguration
    static class Stub {
        static final List<AuditFilter> FILTERS = new ArrayList<>();
        static final List<Pageable> PAGES = new ArrayList<>();
        static int total = 60;

        @Bean
        AuditPort auditPort() {
            return (filter, pageable) -> {
                FILTERS.add(filter);
                PAGES.add(pageable.requireSortIn(AuditPort.SORT_FIELDS));
                var items = IntStream.range(0, total).skip(pageable.offset()).limit(pageable.size())
                        .mapToObj(i -> new AuditEntry(T0.minusMinutes(i), "admin", "SAMPLE_ADDED", "sample:" + i,
                                i == 0 ? "<b>szczegół</b>" : null))
                        .toList();
                return new PageOf<>(items, pageable.page(), pageable.size(), total, pageable.sort());
            };
        }
    }

    @Autowired
    MockMvc mvc;

    @BeforeEach
    void reset() {
        Stub.FILTERS.clear();
        Stub.PAGES.clear();
        Stub.total = 60;
    }

    private Document html(MockHttpServletRequestBuilder request, int status) throws Exception {
        return Jsoup.parse(mvc.perform(request).andExpect(status().is(status)).andReturn().getResponse()
                .getContentAsString());
    }

    @Test
    void firstPageIsNewestFirstWithLinkToOlderEntries() throws Exception {
        var doc = html(get("/admin/audit"), 200);

        assertThat(Stub.PAGES).containsExactly(new Pageable(0, Pageable.DEFAULT_SIZE, "at,desc"));
        assertThat(Stub.FILTERS).containsExactly(AuditFilter.all());
        assertThat(doc.select("#audit tbody tr")).hasSize(25);
        assertThat(doc.select("#audit caption").text()).isEqualTo("Wpisy: 60 · strona 1 z 3");
        assertThat(doc.select("a[rel=next]").attr("href")).isEqualTo("/admin/audit?page=1");
        assertThat(doc.select("a[rel=prev]")).isEmpty();
        assertThat(doc.select("#audit tbody tr").first().select("td").last().text()).isEqualTo("<b>szczegół</b>");
        assertThat(doc.select("#audit b")).as("szczegóły escapowane").isEmpty();
        assertThat(doc.select("nav a[aria-current=page]").text()).isEqualTo("Audyt");
    }

    @Test
    void filterComesFromTheUrlAndIsKeptInPageLinks() throws Exception {
        var doc = html(get("/admin/audit").queryParam("actor", " jan kowalski ").queryParam("action", "MODEL_PROMOTED")
                .queryParam("from", "2026-12-01").queryParam("to", "2026-12-14").queryParam("page", "1"), 200);

        assertThat(Stub.FILTERS).containsExactly(new AuditFilter("jan kowalski", "MODEL_PROMOTED",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 14)));
        assertThat(Stub.PAGES.getFirst().page()).isEqualTo(1);
        assertThat(doc.select("a[rel=prev]").attr("href"))
                .isEqualTo("/admin/audit?actor=jan%20kowalski&action=MODEL_PROMOTED&from=2026-12-01&to=2026-12-14");
        assertThat(doc.select("a[rel=next]").attr("href")).endsWith("&to=2026-12-14&page=2");
        assertThat(doc.select("#audit-actor").val()).isEqualTo(" jan kowalski ");
        assertThat(doc.select("#audit-from").attr("type")).isEqualTo("date");
    }

    @Test
    void htmxGetsOnlyTheSectionAndHistoryRestoreGetsThePage() throws Exception {
        var fragment = mvc.perform(get("/admin/audit").header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(header().string("Vary", "HX-Request"))
                .andReturn().getResponse().getContentAsString();
        assertThat(fragment).doesNotContain("<html").contains("id=\"audit\"");
        var section = Jsoup.parseBodyFragment(fragment).selectFirst("#audit");
        assertThat(section.attr("hx-target")).isEqualTo("#audit");
        assertThat(section.attr("hx-push-url")).isEqualTo("true");

        var restored = mvc.perform(get("/admin/audit").header("HX-Request", "true")
                        .header("HX-History-Restore-Request", "true"))
                .andReturn().getResponse().getContentAsString();
        assertThat(restored).contains("<html");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "from|2026-13-01|from|Podaj datę w formacie RRRR-MM-DD.",
            "to|wczoraj|to|Podaj datę w formacie RRRR-MM-DD.",
            "page|-1|page|Nieprawidłowy numer strony — wróć do pierwszej strony.",
            "page|abc|page|Nieprawidłowy numer strony — wróć do pierwszej strony."})
    void invalidFilterIsUnprocessableWithMessageAtTheField(String param, String value, String field, String message)
            throws Exception {
        var doc = html(get("/admin/audit").queryParam(param, value), 422);

        assertThat(Stub.FILTERS).as("port nie dostaje błędnego filtra").isEmpty();
        assertThat(doc.text()).contains(message, "Popraw filtr, żeby zobaczyć wpisy.");
        if (!"page".equals(field)) {
            assertThat(doc.select("#audit-" + field).attr("aria-invalid")).isEqualTo("true");
            assertThat(doc.select("#audit-" + field).attr("aria-describedby")).isEqualTo("audit-" + field + "-error");
            assertThat(doc.select("#audit-" + field).val()).isEqualTo(value);
        }
    }

    @Test
    void rangeEndingBeforeStartIsReportedAtTheEndDate() throws Exception {
        var doc = html(get("/admin/audit").queryParam("from", "2026-12-14").queryParam("to", "2026-12-01"), 422);

        assertThat(doc.select("#audit-to-error").text()).contains("Data końcowa jest wcześniejsza niż początkowa.");
        assertThat(doc.select("#audit-from").attr("aria-invalid")).isEmpty();
    }

    @Test
    void overlongFilterValueIsRejectedBeforeThePort() throws Exception {
        var doc = html(get("/admin/audit").queryParam("actor", "x".repeat(101)), 422);

        assertThat(Stub.FILTERS).isEmpty();
        assertThat(doc.select("#audit-actor-error").text()).contains("Najwyżej 100 znaków.");
    }

    @Test
    void emptyResultIsDescribed() throws Exception {
        Stub.total = 0;
        var doc = html(get("/admin/audit").queryParam("action", "NOTHING"), 200);

        assertThat(doc.text()).contains("Brak wpisów dla tego filtra.");
        assertThat(doc.select("a[rel]")).isEmpty();
    }

    @Test
    void hrefEncodesFilterValues() {
        assertThat(AuditController.href("ąę & x", null, "", null, 0)).isEqualTo("/admin/audit?actor=%C4%85%C4%99%20%26%20x");
        assertThat(AuditController.href("a+b=c", null, null, null, 0)).isEqualTo("/admin/audit?actor=a%2Bb%3Dc");
        assertThat(AuditController.href(null, null, null, null, 3)).isEqualTo("/admin/audit?page=3");
        assertThat(AuditController.href(" ", null, null, null, 0)).isEqualTo("/admin/audit");
    }
}
