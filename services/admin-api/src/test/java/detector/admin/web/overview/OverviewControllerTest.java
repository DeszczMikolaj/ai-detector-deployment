package detector.admin.web.overview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.application.view.AlertItem;
import detector.admin.application.view.Severity;
import detector.admin.web.StubOverviewPort;
import detector.admin.web.ui.Texts;
import gg.jte.springframework.boot.autoconfigure.JteAutoConfiguration;
import gg.jte.springframework.boot.autoconfigure.ServletJteAutoConfiguration;
import java.util.List;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** Przegląd: strona, fragment z wersją stanu (204/200), przekierowanie bez htmx, formaty polskie. */
@WebMvcTest
@Import({Texts.class, StubOverviewPort.class})
@ImportAutoConfiguration({JteAutoConfiguration.class, ServletJteAutoConfiguration.class,
        MessageSourceAutoConfiguration.class})
class OverviewControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    StubOverviewPort port;

    @Test
    void rootRedirectsToOverview() throws Exception {
        mvc.perform(get("/")).andExpect(status().isSeeOther()).andExpect(header().string("Location", "/admin"));
    }

    @Test
    void pageRendersStatusFragmentThatPollsWithItsVersion() throws Exception {
        var html = mvc.perform(get("/admin")).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
        var doc = Jsoup.parse(html);

        var status = doc.selectFirst("#overview-status");
        assertThat(status.attr("hx-get")).isEqualTo("/admin/fragments/overview-status?v=7");
        assertThat(status.attr("hx-trigger")).isEqualTo("every 10s");
        assertThat(status.attr("hx-target")).isEqualTo("this");
        assertThat(status.attr("hx-swap")).isEqualTo("outerHTML");
        assertThat(doc.select("#champion-title + p").text()).as("wersja w formacie rejestru, bez doklejania v")
                .isEqualTo("v2");
        assertThat(status.text()).contains("0,914", "0,042", "0,50", "23.11.2026 09:00", "1 234");
        assertThat(doc.select("progress").attr("max")).isEqualTo("50");
        assertThat(doc.select("progress").attr("value")).as("pasek nie wychodzi poza maksimum").isEqualTo("50");
        assertThat(status.text()).contains("Wystarczy próbek", "Czeka na decyzję: 2");
        assertThat(doc.select(".badge--running").text()).isEqualTo("●Generacja");
        assertThat(status.text()).contains("2 / 4", "spot");
    }

    @Test
    void alertsCarrySymbolTextAndOptionalLink() throws Exception {
        var doc = Jsoup.parse(mvc.perform(get("/admin")).andReturn().getResponse().getContentAsString());

        var alerts = doc.select("#alerts-title ~ ul li");
        assertThat(alerts).hasSize(2);
        assertThat(alerts.get(0).select(".badge--danger").text()).isEqualTo("✗Błąd");
        assertThat(alerts.get(0).select("a").attr("href")).isEqualTo("/admin/runs/3/jobs");
        assertThat(alerts.get(0).select("a").text()).isEqualTo("Nieudane zadania uruchomienia");
        assertThat(alerts.get(0).select(".text-help").text()).isEqualTo("Nieudane fragmenty generacji: 1");
        assertThat(alerts.get(0).select("time").attr("datetime")).isEqualTo("2026-12-14T08:00Z");
        assertThat(alerts.get(1).select(".badge--neutral").text()).isEqualTo("○Informacja");
        assertThat(alerts.get(1).select("a")).isEmpty();
        assertThat(alerts.get(1).select("time")).isEmpty();
        assertThat(alerts.select("code")).as("znane kody bez surowego kodu").isEmpty();
        assertThat(doc.select("table tbody tr")).hasSize(1);
    }

    @Test
    void newAlertCodesFromR03HaveTitlesAndUnknownCodesStaySafe() throws Exception {
        port.alerts = List.of(
                new AlertItem(Severity.WARNING, "NO_CHAMPION", "Rejestr modeli nie ma championa", null, "/models"),
                new AlertItem(Severity.WARNING, "CHAMPION_REPORT_MISSING", "Champion v2 nie ma raportu", null,
                        "/admin/models/v2"),
                new AlertItem(Severity.WARNING, "RUNNABLE_TOO_LONG", "Zadania czekające: 2", null,
                        "javascript:alert(1)"),
                new AlertItem(Severity.ERROR, "ALIAS_MISMATCH", "alias 8, rejestr 6", null, "https://example.org/admin"),
                new AlertItem(Severity.INFO, "SOMETHING_NEW", "<b>treść</b>", null, "/admin/x"));
        try {
            var doc = Jsoup.parse(mvc.perform(get("/admin")).andReturn().getResponse().getContentAsString());

            var alerts = doc.select("#alerts-title ~ ul li");
            assertThat(alerts.eachAttr("data-alert-code")).containsExactly("NO_CHAMPION", "CHAMPION_REPORT_MISSING",
                    "RUNNABLE_TOO_LONG", "ALIAS_MISMATCH", "SOMETHING_NEW");
            assertThat(alerts.get(0).text()).contains("Brak championa w rejestrze modeli");
            assertThat(alerts.get(0).select("a")).as("ścieżka bez /admin nie jest linkiem").isEmpty();
            assertThat(alerts.get(1).select("a").attr("href")).isEqualTo("/admin/models/v2");
            assertThat(alerts.get(2).select("a")).isEmpty();
            assertThat(alerts.get(2).text()).contains("Zadania zbyt długo czekają na zasoby");
            assertThat(alerts.get(3).select("a")).isEmpty();
            assertThat(alerts.get(3).text()).contains("Alias champion niezgodny z rejestrem modeli");
            var unknown = alerts.get(4);
            assertThat(unknown.select("a").text()).isEqualTo("Alert bez opisu w panelu");
            assertThat(unknown.select("a").attr("href")).isEqualTo("/admin/x");
            assertThat(unknown.select("code").text()).isEqualTo("SOMETHING_NEW");
            assertThat(unknown.select("b")).as("treść z portu jest escapowana").isEmpty();
            assertThat(unknown.select(".text-help").text()).isEqualTo("<b>treść</b>");
        } finally {
            port.alerts = StubOverviewPort.defaultAlerts();
        }
    }

    @Test
    void missingAiMinIsShownAsDash() throws Exception {
        port.aiMin = null;
        try {
            var doc = Jsoup.parse(mvc.perform(get("/admin")).andReturn().getResponse().getContentAsString());
            assertThat(doc.select("#champion-title ~ dl dd.num").eachText()).containsExactly("0,914", "0,042", "—");
        } finally {
            port.aiMin = 0.5;
        }
    }

    @Test
    void fragmentWithoutVersionOrWithZeroReturnsTheFragment() throws Exception {
        mvc.perform(get(OverviewController.FRAGMENT).header("HX-Request", "true")).andExpect(status().isOk());
        mvc.perform(get(OverviewController.FRAGMENT).queryParam("v", "0").header("HX-Request", "true"))
                .andExpect(status().isOk());
    }

    @Test
    void anyDifferentVersionIsNewContentBecauseVersionsAreHashes() throws Exception {
        var response = mvc.perform(get(OverviewController.FRAGMENT).queryParam("v", "123456789")
                        .header("HX-Request", "true"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(Jsoup.parseBodyFragment(response).selectFirst("#overview-status").attr("hx-get"))
                .endsWith("?v=7");
    }

    @Test
    void fragmentWithCurrentVersionIsNoContent() throws Exception {
        mvc.perform(get(OverviewController.FRAGMENT).queryParam("v", "7").header("HX-Request", "true"))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Vary", "HX-Request"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().string(""));
    }

    @Test
    void fragmentWithOlderVersionReturnsOnlyTheFragmentWithNewVersion() throws Exception {
        port.version = 9;
        try {
            var response = mvc.perform(get(OverviewController.FRAGMENT).queryParam("v", "7")
                            .header("HX-Request", "true"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Vary", "HX-Request"))
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andReturn().getResponse().getContentAsString();

            assertThat(response).doesNotContain("<html", "<head");
            var fragment = Jsoup.parseBodyFragment(response).selectFirst("#overview-status");
            assertThat(fragment.attr("hx-get")).endsWith("?v=9");
        } finally {
            port.version = 7;
        }
    }

    @Test
    void fragmentWithoutHtmxRedirectsToPage() throws Exception {
        mvc.perform(get(OverviewController.FRAGMENT).queryParam("v", "1"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "/admin"));
    }

    @Test
    void emptyStatesAreDescribed() throws Exception {
        port.withRun = false;
        try {
            var doc = Jsoup.parse(mvc.perform(get("/admin")).andReturn().getResponse().getContentAsString());
            assertThat(doc.select("#run-title ~ p").text()).isEqualTo("Brak trwającego uruchomienia.");
        } finally {
            port.withRun = true;
        }
    }
}
