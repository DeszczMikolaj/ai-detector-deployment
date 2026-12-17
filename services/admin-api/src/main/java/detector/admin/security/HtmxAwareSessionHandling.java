package detector.admin.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.session.InvalidSessionStrategy;

/**
 * Brak sesji i sesja wygasła (WF-A-01, kontrakt z admin-ui w #85): zwykłe żądanie dostaje przekierowanie na stronę
 * logowania ({@code ?expired} po wygaśnięciu), a żądanie htmx — 401 z {@code HX-Refresh: true}, bo przekierowanie
 * wstawiłoby stronę logowania do fragmentu; {@code admin.js} przeładowuje wtedy stronę.
 */
final class HtmxAwareSessionHandling implements AuthenticationEntryPoint, InvalidSessionStrategy {

    static final String HX_REQUEST = "HX-Request";
    static final String HX_REFRESH = "HX-Refresh";

    static boolean isHtmx(HttpServletRequest request) {
        return "true".equals(request.getHeader(HX_REQUEST));
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        respond(request, response, "/login");
    }

    @Override
    public void onInvalidSessionDetected(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // Nowa sesja przed odpowiedzią: następne żądanie przeglądarki nie trafi znów na nieważny identyfikator.
        request.getSession(true);
        respond(request, response, "/login?expired");
    }

    private static void respond(HttpServletRequest request, HttpServletResponse response, String target)
            throws IOException {
        if (isHtmx(request)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setHeader(HX_REFRESH, "true");
            return;
        }
        response.sendRedirect(request.getContextPath() + target);
    }
}
