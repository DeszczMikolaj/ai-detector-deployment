package detector.admin.web.models;

import detector.admin.application.port.ModelPort;
import detector.admin.application.port.NotFoundException;
import detector.admin.web.error.ViewUnavailableException;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Rejestr modeli (WF-A-09) i szczegóły z raportem champion vs challenger (WF-A-10, A3 cz. 1). Bramki G1–G6, metryki,
 * przekroje i {@code promotable} pochodzą z raportu — widok niczego nie przelicza (ADR-0012, zasada 5). Akcje
 * (promocja, przywrócenie, odrzucenie) dochodzą w A3 cz. 2.
 */
@Controller
class ModelsController {

    static final String LIST = "/admin/models";

    /** Format wersji z rejestru ({@code ml.model_registry.model_version}, schemat R02): {@code v2}, {@code v1.1}. */
    static final Pattern VERSION = Pattern.compile("v[1-9][0-9]{0,8}(\\.[1-9][0-9]{0,8})?");

    private final ObjectProvider<ModelPort> models;

    ModelsController(ObjectProvider<ModelPort> models) {
        this.models = models;
    }

    @GetMapping(LIST)
    String list(Model model) {
        model.addAttribute("models", port().list());
        return "models/list";
    }

    @GetMapping(LIST + "/{version}")
    String detail(@PathVariable String version, Model model) {
        // Ścieżka spoza formatu rejestru nie trafia do portu ani do zapytań — od razu 404.
        if (!VERSION.matcher(version).matches()) {
            throw new NotFoundException("model", "spoza formatu rejestru");
        }
        model.addAttribute("detail", port().detail(version));
        return "models/detail";
    }

    private ModelPort port() {
        return ViewUnavailableException.require(models, ModelPort.class);
    }
}
