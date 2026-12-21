package detector.admin.web.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.web.PanelWebTest;
import detector.admin.web.StubModelPort;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** Rejestr modeli i raport: wartości z raportu bez przeliczania, wersje w formacie rejestru, 404 dla obcych ścieżek. */
@WebMvcTest(ModelsController.class)
@PanelWebTest
@Import(StubModelPort.class)
class ModelsControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    StubModelPort port;

    private Document page(String path) throws Exception {
        return Jsoup.parse(mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString());
    }

    @Test
    void listShowsEveryModelWithStatusSymbolAndLink() throws Exception {
        var doc = page("/admin/models");

        var rows = doc.select("tbody tr");
        assertThat(rows.eachText()).hasSize(4);
        assertThat(rows.select("th a").eachAttr("href"))
                .containsExactly("/admin/models/v3", "/admin/models/v2", "/admin/models/v1.1", "/admin/models/v1");
        assertThat(rows.get(0).select(".badge--running").text()).isEqualTo("◆Challenger");
        assertThat(rows.get(1).select(".badge--ok").text()).isEqualTo("●Champion");
        assertThat(rows.get(1).text()).contains("nadal", "0,927", "#5");
        assertThat(rows.get(2).select(".badge--danger").text()).isEqualTo("✗Odrzucony");
        assertThat(rows.get(2).select("td.table__num").eachText()).containsExactly("—", "—");
        assertThat(rows.get(3).select(".badge--neutral").text()).isEqualTo("○Archiwalny");
        assertThat(doc.select("nav a[aria-current=page]").text()).isEqualTo("Modele");
    }

    @Test
    void reportSectionsHaveAChartNextToTheTableSharesAndFeatureNames() throws Exception {
        var doc = page("/admin/models/v3");

        var chart = doc.selectFirst("#calibration-title ~ div figure svg");
        assertThat(chart).isNotNull();
        assertThat(chart.attr("aria-hidden")).as("tabela obok jest odpowiednikiem tekstowym").isEqualTo("true");
        assertThat(chart.select("polyline")).hasSize(2);
        assertThat(chart.select("polyline").last().attr("points")).isEqualTo("20.0,75.0 80.0,25.0");
        assertThat(doc.select("#calibration-title ~ div table tbody tr")).hasSize(2);
        assertThat(doc.select("#confusion-title ~ div tbody td").first().text()).isEqualTo("180 (90,0 %)");
        assertThat(doc.select("#importance-title ~ table tbody th").first().text())
                .as("etykieta z raportu ma pierwszeństwo").startsWith("Bogactwo słownictwa");
    }

    @Test
    void detailShowsGatesFromTheReportWithoutRecomputingThem() throws Exception {
        var doc = page("/admin/models/v3");

        assertThat(doc.select("h1").text()).isEqualTo("Model v3");
        assertThat(doc.text()).contains("Challenger v3 porównany z championem v2", "zbiór testowy test-v1, 400 tekstów");
        assertThat(doc.select("#promotable-summary .badge--ok").text())
                .startsWith("✓Bramki blokujące spełnione");
        var gate = doc.select("#gates tbody tr").first();
        assertThat(gate.select("th").text()).isEqualTo("G1 ROC-AUC nie gorsze");
        assertThat(gate.select("td.table__num").eachText()).containsExactly("0,910", "0,930", "+0,020", "[+0,010; +0,030]");
        assertThat(gate.select(".badge--ok").text()).isEqualTo("✓Spełniona");
        assertThat(gate.text()).contains("blokująca");
        assertThat(doc.select("#slices-DOMAIN-title").text()).isEqualTo("Przekroje według domeny (ROC AUC)");
        assertThat(doc.select("#slices-GENERATOR-title")).as("brak przekrojów generatora — brak sekcji").isEmpty();
        assertThat(doc.text()).contains("Bogactwo słownictwa", "ttr", "Model 2, próg 0,50", "100 %");
        assertThat(doc.select("nav a[aria-current=page]").text()).isEqualTo("Modele");
    }

    @Test
    void failedBlockingGateIsShownAsBlockingPromotion() throws Exception {
        port.promotable = false;
        try {
            var doc = page("/admin/models/v3");

            assertThat(doc.select("#promotable-summary .badge--danger").text())
                    .startsWith("✗Co najmniej jedna bramka blokująca niespełniona");
            assertThat(doc.select("#gates tbody tr .badge--danger").text()).isEqualTo("✗Niespełniona");
            assertThat(doc.select("section.panel--emphasis")).hasSize(1);
        } finally {
            port.promotable = true;
        }
    }

    @Test
    void modelWithoutReportSaysSo() throws Exception {
        var doc = page("/admin/models/v1");

        assertThat(doc.text()).contains("Ten model nie ma raportu ewaluacji");
        assertThat(doc.select("#gates")).isEmpty();
    }

    @Test
    void unknownModelIsNotFound() throws Exception {
        mvc.perform(get("/admin/models/v9")).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2", "v0", "v01", "V2", "v2.0", "v2.1.1", "vx", "v12345678901"})
    void pathOutsideRegistryFormatNeverReachesThePort(String version) throws Exception {
        port.calls.clear();
        mvc.perform(get("/admin/models/" + version)).andExpect(status().isNotFound());
        assertThat(port.calls).isEmpty();
    }
}
