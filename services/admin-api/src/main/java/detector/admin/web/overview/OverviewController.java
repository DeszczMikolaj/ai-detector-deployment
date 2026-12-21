package detector.admin.web.overview;

import detector.admin.application.port.OverviewPort;
import detector.admin.web.error.ViewUnavailableException;
import detector.admin.web.htmx.Polling;
import detector.admin.web.ui.Texts;
import io.github.wimdeblauwe.htmx.spring.boot.mvc.HxRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.view.RedirectView;

/**
 * Przegląd stanu (WF-A-11, A2): strona {@code /admin} i fragment {@code overview-status} odpytywany co 10 s z wersją
 * stanu (D9: skrót treści widoku — brak {@code v} albo 0 → 200, ta sama wersja → 204, inna → 200 z nową wersją w
 * {@code hx-get}). Przegląd nie ma stanu końcowego, więc fragment odpowiada tylko 204 albo 200. Bez realizacji
 * {@link OverviewPort} (domyślny profil przed R03/P09) widok odpowiada 503.
 */
@Controller
class OverviewController {

    static final String PAGE = "/admin";
    static final String FRAGMENT = "/admin/fragments/overview-status";

    private final ObjectProvider<OverviewPort> overview;
    private final Texts texts;

    OverviewController(ObjectProvider<OverviewPort> overview, Texts texts) {
        this.overview = overview;
        this.texts = texts;
    }

    @GetMapping("/")
    RedirectView root() {
        return seeOther(PAGE);
    }

    @GetMapping(PAGE)
    String page(Model model) {
        var view = port().overview(0).orElseThrow();
        model.addAttribute("overview", view);
        model.addAttribute("alerts", AlertRow.of(view.alerts(), texts));
        return "overview";
    }

    @HxRequest
    @GetMapping(FRAGMENT)
    ModelAndView status(@RequestParam(name = "v", defaultValue = "0") long sinceVersion,
                        HttpServletResponse response) {
        return port().overview(sinceVersion)
                .map(view -> Polling.fragment(response, "overview/status",
                        Map.of("overview", view, "alerts", AlertRow.of(view.alerts(), texts)), false))
                .orElseGet(() -> Polling.noChange(response));
    }

    /** Fragment otwarty bezpośrednio (bez htmx) prowadzi do pełnej strony. */
    @GetMapping(FRAGMENT)
    RedirectView statusWithoutHtmx() {
        return seeOther(PAGE);
    }

    private OverviewPort port() {
        OverviewPort port = overview.getIfAvailable();
        if (port == null) {
            throw new ViewUnavailableException("OverviewPort");
        }
        return port;
    }

    private static RedirectView seeOther(String path) {
        var redirect = new RedirectView(path);
        redirect.setStatusCode(HttpStatus.SEE_OTHER);
        return redirect;
    }
}
