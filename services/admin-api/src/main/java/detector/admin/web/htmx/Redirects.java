package detector.admin.web.htmx;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.View;
import org.springframework.web.servlet.view.RedirectView;

/**
 * Post/Redirect/Get po poleceniu: zwykły formularz dostaje 303 z {@code Location}, żądanie htmx — 200 bez treści z
 * {@code HX-Redirect} (pełne przejście, bez podmiany fragmentu). Adres zawsze względny, wewnątrz panelu.
 */
public final class Redirects {

    private static final View EMPTY = new View() {
        @Override
        public void render(Map<String, ?> model, HttpServletRequest request, HttpServletResponse response) {
            // HX-Redirect: htmx przechodzi pod adres z nagłówka, treść nie jest potrzebna.
        }
    };

    private Redirects() {
    }

    public static ModelAndView seeOther(String path, boolean htmx, HttpServletResponse response) {
        if (!path.startsWith("/admin")) {
            throw new IllegalArgumentException("Przekierowanie tylko w obrębie panelu: " + path);
        }
        if (htmx) {
            response.setHeader("HX-Redirect", path);
            var mav = new ModelAndView(EMPTY);
            mav.setStatus(HttpStatus.OK);
            return mav;
        }
        var redirect = new RedirectView(path);
        redirect.setStatusCode(HttpStatus.SEE_OTHER);
        redirect.setExposeModelAttributes(false);
        return new ModelAndView(redirect);
    }
}
