package detector.admin.web.models;

import detector.admin.application.port.ModelPort;
import detector.admin.application.view.PromotionStatusView;
import detector.admin.web.error.ViewUnavailableException;
import detector.admin.web.htmx.Polling;
import io.github.wimdeblauwe.htmx.spring.boot.mvc.HxRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.view.RedirectView;

/**
 * Postęp procedury wydania (promocja, przywrócenie; D1). Port nie zna kroków pośrednich ani wersji stanu, więc
 * fragment co 2 s odpowiada 200, a po stanie końcowym 286 (bez 204). Czas od startu liczy serwer. Zegar z kontekstu
 * (R03 i profil {@code demo} dostarczają {@code Clock}), bez jednoznacznego — systemowy UTC.
 */
@Controller
class PromotionsController {

    static final String PAGE = "/admin/promotions/{id}";
    static final String FRAGMENT = "/admin/promotions/{id}/fragments/status";

    private final ObjectProvider<ModelPort> models;
    private final ObjectProvider<Clock> clock;

    PromotionsController(ObjectProvider<ModelPort> models, ObjectProvider<Clock> clock) {
        this.models = models;
        this.clock = clock;
    }

    @GetMapping(PAGE)
    String page(@PathVariable long id, Model model) {
        var promotion = port().promotion(id);
        model.addAttribute("promotion", promotion);
        model.addAttribute("elapsed", elapsed(promotion));
        return "promotions/page";
    }

    @HxRequest
    @GetMapping(FRAGMENT)
    ModelAndView status(@PathVariable long id, HttpServletResponse response) {
        var promotion = port().promotion(id);
        return Polling.fragment(response, "promotions/status",
                Map.of("promotion", promotion, "elapsed", elapsed(promotion)), promotion.terminal());
    }

    /** Fragment otwarty bez htmx prowadzi do pełnej strony postępu. */
    @GetMapping(FRAGMENT)
    RedirectView statusWithoutHtmx(@PathVariable long id) {
        var redirect = new RedirectView("/admin/promotions/" + id);
        redirect.setStatusCode(HttpStatus.SEE_OTHER);
        redirect.setExposeModelAttributes(false);
        return redirect;
    }

    /** Od startu do końca procedury albo do teraz; nigdy ujemny (rozjazd zegarów). */
    Duration elapsed(PromotionStatusView promotion) {
        OffsetDateTime end = promotion.finishedAt()
                .orElseGet(() -> OffsetDateTime.now(clock.getIfUnique(Clock::systemUTC)));
        Duration duration = Duration.between(promotion.startedAt(), end);
        return duration.isNegative() ? Duration.ZERO : duration;
    }

    private ModelPort port() {
        return ViewUnavailableException.require(models, ModelPort.class);
    }
}
