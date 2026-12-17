package detector.admin.web.catalog;

import detector.admin.application.port.CatalogPort;
import detector.admin.web.error.ViewUnavailableException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Katalog generatorów — lokalnych LLM (WF-A-10 w etapie IV, A12): tylko odczyt. */
@Controller
class GeneratorsController {

    static final String PATH = "/admin/generators";

    private final ObjectProvider<CatalogPort> catalog;

    GeneratorsController(ObjectProvider<CatalogPort> catalog) {
        this.catalog = catalog;
    }

    @GetMapping(PATH)
    String generators(Model model) {
        model.addAttribute("generators", ViewUnavailableException.require(catalog, CatalogPort.class).generators());
        return "generators";
    }
}
