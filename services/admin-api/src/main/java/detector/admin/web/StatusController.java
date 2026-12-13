package detector.admin.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Tymczasowa strona startowa szkieletu (M01): potwierdza, że aplikacja, baza i prekompilowane szablony JTE działają.
 * Zastępuje ją układ panelu i przegląd stanu z P05.
 */
@Controller
class StatusController {

    private final String applicationName;

    StatusController(@Value("${spring.application.name}") String applicationName) {
        this.applicationName = applicationName;
    }

    @GetMapping("/")
    String index(Model model) {
        model.addAttribute("applicationName", applicationName);
        return "status";
    }
}
