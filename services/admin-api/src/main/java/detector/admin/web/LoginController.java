package detector.admin.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Strona logowania (WF-A-01). Formularz wysyła {@code username} i {@code password} metodą POST na {@code /login} —
 * obsługuje go Spring Security ({@code detector.admin.security}). Parametry {@code error}, {@code locked} (blokada pary
 * login–IP po 5 nieudanych próbach), {@code logout} i {@code expired} (wygaśnięcie sesji po 30 min bezczynności)
 * ustawiają jego przekierowania.
 */
@Controller
class LoginController {

    @GetMapping("/login")
    String login(@RequestParam(required = false) String error, @RequestParam(required = false) String locked,
                 @RequestParam(required = false) String logout, @RequestParam(required = false) String expired,
                 Model model) {
        model.addAttribute("login", new LoginView(error != null, locked != null, logout != null, expired != null));
        return "login";
    }
}
