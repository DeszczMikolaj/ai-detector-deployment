package detector.admin.web.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.application.port.CatalogPort;
import detector.admin.application.view.LlmCatalogEntry;
import detector.admin.web.ui.Texts;
import gg.jte.springframework.boot.autoconfigure.JteAutoConfiguration;
import gg.jte.springframework.boot.autoconfigure.ServletJteAutoConfiguration;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** Katalog generatorów: rozmiar, skrócona suma z pełną w {@code title}, stan słowem i symbolem. */
@WebMvcTest(GeneratorsController.class)
@Import({Texts.class, GeneratorsControllerTest.Stub.class})
@ImportAutoConfiguration({JteAutoConfiguration.class, ServletJteAutoConfiguration.class,
        MessageSourceAutoConfiguration.class})
class GeneratorsControllerTest {

    static final String SHA = "a".repeat(64);

    @TestConfiguration
    static class Stub {
        static final List<LlmCatalogEntry> ENTRIES = new ArrayList<>();

        @Bean
        CatalogPort catalogPort() {
            return () -> List.copyOf(ENTRIES);
        }
    }

    @Autowired
    MockMvc mvc;

    @Test
    void catalogShowsEachGenerator() throws Exception {
        Stub.ENTRIES.clear();
        Stub.ENTRIES.add(new LlmCatalogEntry(1, "bielik", "11b-v2.3-instruct", "Q4_K_M", 6_720_000_000L, SHA,
                "Apache-2.0", "c0ffee1234567890", true, 1240));
        Stub.ENTRIES.add(new LlmCatalogEntry(2, "pllum", "8b-instruct", "Q5_K_M", 5_730_000_000L, SHA, "Llama 3.1",
                null, false, 0));

        var doc = Jsoup.parse(mvc.perform(get("/admin/generators")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());

        var rows = doc.select("tbody tr");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).select("th").text()).isEqualTo("bielik-11b-v2.3-instruct");
        assertThat(rows.get(0).text()).contains("6,72 GB", "aaaaaaaaaaaa…", "Apache-2.0", "c0ffee123456…",
                "1 240");
        assertThat(rows.get(0).select("code[title]").attr("title")).isEqualTo(SHA);
        assertThat(rows.get(0).select(".badge--ok").text()).isEqualTo("●Aktywny");
        assertThat(rows.get(1).select(".badge--neutral").text()).isEqualTo("○Nieaktywny");
        assertThat(rows.get(1).select("td").get(4).text()).isEqualTo("—");
        assertThat(doc.select("nav a[aria-current=page]").text()).isEqualTo("Generatory");
    }

    @Test
    void emptyCatalogIsDescribed() throws Exception {
        Stub.ENTRIES.clear();
        var doc = Jsoup.parse(mvc.perform(get("/admin/generators")).andReturn().getResponse().getContentAsString());
        assertThat(doc.text()).contains("Katalog nie ma jeszcze generatorów.");
    }
}
