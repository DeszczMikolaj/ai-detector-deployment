package detector.admin.web.htmx;

import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.View;

/**
 * Odpowiedzi fragmentów odpytywanych przez htmx z wersją stanu ({@code porty-i-widoki.md}, „Polling z wersją stanu”):
 * 204 — bez zmian (htmx nic nie podmienia i odpytuje dalej), 200 — nowy fragment z nową wersją, 286 — fragment po
 * stanie końcowym (htmx podmienia go i kończy polling). Zawsze {@code Vary: HX-Request} i {@code no-store}.
 */
public final class Polling {

    /** Kod, po którym htmx przestaje odpytywać ({@code hx-trigger="every …"}). */
    public static final HttpStatusCode STOP_POLLING = HttpStatusCode.valueOf(286);

    private static final View EMPTY = new View() {
        @Override
        public void render(Map<String, ?> model, jakarta.servlet.http.HttpServletRequest request,
                           HttpServletResponse response) {
            // 204: bez treści.
        }
    };

    private Polling() {
    }

    /** Stan się nie zmienił od wersji z żądania. */
    public static ModelAndView noChange(HttpServletResponse response) {
        headers(response);
        var mav = new ModelAndView(EMPTY);
        mav.setStatus(HttpStatus.NO_CONTENT);
        return mav;
    }

    /** Nowy fragment; po stanie końcowym z kodem 286. */
    public static ModelAndView fragment(HttpServletResponse response, String view, Map<String, ?> model,
                                        boolean terminal) {
        headers(response);
        var mav = new ModelAndView(view, model);
        mav.setStatus(terminal ? STOP_POLLING : HttpStatus.OK);
        return mav;
    }

    private static void headers(HttpServletResponse response) {
        response.setHeader("Vary", "HX-Request");
        response.setHeader("Cache-Control", "no-store");
    }
}
