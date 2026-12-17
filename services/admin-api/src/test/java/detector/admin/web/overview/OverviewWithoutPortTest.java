package detector.admin.web.overview;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.web.PanelWebTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Bez realizacji {@code OverviewPort} (np. profil bez atrap przed R03) przegląd odpowiada 503, a kontekst startuje.
 * Test nie zależy od tego, czy w aplikacji jest już adapter R03 — kontekst MVC nie ma żadnej realizacji portu.
 */
@WebMvcTest(OverviewController.class)
@PanelWebTest
class OverviewWithoutPortTest {

    @Autowired
    MockMvc mvc;

    @Test
    void pageAndFragmentAreUnavailable() throws Exception {
        mvc.perform(get("/admin")).andExpect(status().isServiceUnavailable());
        mvc.perform(get(OverviewController.FRAGMENT).header("HX-Request", "true"))
                .andExpect(status().isServiceUnavailable());
    }
}
