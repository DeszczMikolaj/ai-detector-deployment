package detector.admin.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Strona logowania (WF-A-01). Formularz wysyła {@code username} i {@code password} metodą POST na {@code /login} —
 * obsługuje go Spring Security z M08 (#50); do tego czasu strona tylko się renderuje. Parametry {@code error},
 * {@code logout} i {@code expired} ustawiają przekierowania M08 (wygaśnięcie sesji po 30 min bezczynności).
 */
@Controller
class LoginController {

    @GetMapping("/login")
    String login(@RequestParam(required = false) String error, @RequestParam(required = false) String logout,
                 @RequestParam(required = false) String expired, Model model) {
        model.addAttribute("login", new LoginView(error != null, logout != null, expired != null));
        return "login";
    }
}
