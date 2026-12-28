package detector.admin.web.error;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

/**
 * Błędy sprzed kontrolera, których {@link ErrorAdvice} nie widzi: odmowa Spring Security (403), za duże żądanie
 * odrzucone przy czytaniu tokenu CSRF (413), wyjątek filtra (500). Kontener przekazuje je na {@code /error}; zamiast
 * domyślnej strony Spring Boot dostają tę samą stronę albo toast co pozostałe błędy panelu.
 */
@Controller
class FilterErrorController implements ErrorController {

    private final ErrorAdvice errors;

    FilterErrorController(ErrorAdvice errors) {
        this.errors = errors;
    }

    @RequestMapping("/error")
    ModelAndView error(HttpServletRequest request, HttpServletResponse response) {
        // Bez kodu: ktoś otworzył /error wprost.
        Object code = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        HttpStatus status = code instanceof Integer value ? HttpStatus.resolve(value) : HttpStatus.NOT_FOUND;
        return errors.forStatus(status == null ? HttpStatus.INTERNAL_SERVER_ERROR : status, request, response);
    }
}
