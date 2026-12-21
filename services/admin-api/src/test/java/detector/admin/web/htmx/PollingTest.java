package detector.admin.web.htmx;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Kody pollingu z wersją stanu: 204 bez zmian, 200 nowy fragment, 286 po stanie końcowym. */
class PollingTest {

    @Test
    void noChangeIs204WithEmptyBodyAndCacheHeaders() throws Exception {
        var response = new MockHttpServletResponse();
        var mav = Polling.noChange(response);

        assertThat(mav.getStatus()).isEqualTo(HttpStatus.NO_CONTENT);
        mav.getView().render(Map.of(), new MockHttpServletRequest(), response);
        assertThat(response.getContentAsString()).isEmpty();
        assertThat(response.getHeader("Vary")).isEqualTo("HX-Request");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void changedFragmentIs200AndTerminalIs286() {
        var response = new MockHttpServletResponse();

        var changed = Polling.fragment(response, "runs/status", Map.of("run", 1), false);
        var finished = Polling.fragment(response, "runs/status", Map.of("run", 1), true);

        assertThat(changed.getStatus()).isEqualTo(HttpStatus.OK);
        assertThat(changed.getViewName()).isEqualTo("runs/status");
        assertThat(changed.getModel()).containsEntry("run", 1);
        assertThat(finished.getStatus().value()).isEqualTo(286);
        assertThat(response.getHeader("Vary")).isEqualTo("HX-Request");
    }
}
