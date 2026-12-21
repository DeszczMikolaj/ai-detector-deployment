package detector.admin.web.models;

import detector.admin.application.port.ModelPort;
import detector.admin.application.port.NotFoundException;
import detector.admin.web.error.ViewUnavailableException;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Rejestr modeli (WF-A-09) i szczegóły z raportem champion vs challenger (WF-A-10). Bramki G1–G6, metryki,
 * przekroje i {@code promotable} pochodzą z raportu — widok niczego nie przelicza (ADR-0012, zasada 5). Akcje
 * (A3 cz. 2) są w oknach dialogowych tej strony; dostępność każdej z nich pochodzi z portu.
 */
@Controller
@EnableConfigurationProperties(ModelActionsSettings.class)
class ModelsController {

    static final String LIST = "/admin/models";

    /** Format wersji z rejestru ({@code ml.model_registry.model_version}, schemat R02): {@code v2}, {@code v1.1}. */
    static final Pattern VERSION = Pattern.compile("v[1-9][0-9]{0,8}(\\.[1-9][0-9]{0,8})?");

    private final ObjectProvider<ModelPort> models;
    private final ModelActionsSettings settings;

    ModelsController(ObjectProvider<ModelPort> models, ModelActionsSettings settings) {
        this.models = models;
        this.settings = settings;
    }

    @GetMapping(LIST)
    String list(Model model) {
        model.addAttribute("models", port().list());
        return "models/list";
    }

    @GetMapping(LIST + "/{version}")
    String detail(@PathVariable String version, @RequestParam(required = false) String done, Model model) {
        // Ścieżka spoza formatu rejestru nie trafia do portu ani do zapytań — od razu 404.
        if (!VERSION.matcher(version).matches()) {
            throw new NotFoundException("model", "spoza formatu rejestru");
        }
        var port = port();
        var detail = port.detail(version);
        model.addAttribute("detail", detail);
        // S6: bez flagi żadnych przycisków akcji (promocja, przywrócenie, odrzucenie).
        model.addAttribute("actions", settings.actionsEnabled() ? ActionForms.forDetail(detail, port) : List.of());
        // Komunikat po Post/Redirect/Get — tylko znana wartość, nic z parametru nie trafia do strony.
        model.addAttribute("done", "rejected".equals(done) ? "rejected" : null);
        return "models/detail";
    }

    private ModelPort port() {
        return ViewUnavailableException.require(models, ModelPort.class);
    }
}
