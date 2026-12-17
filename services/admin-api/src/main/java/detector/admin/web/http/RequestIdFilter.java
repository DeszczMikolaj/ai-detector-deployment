package detector.admin.web.http;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Nadaje każdemu żądaniu {@code request_id} (MDC, atrybut żądania, nagłówek odpowiedzi) i po obsłużeniu zapisuje jedną
 * linię logu {@code http_request}: metoda, wzorzec trasy, status, czas. Nigdy ścieżki z parametrami ani treści
 * (ADR-0006). Poprawny UUID z nagłówka klienta jest przyjmowany, każda inna wartość — zastępowana UUIDv7.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    public static final String ATTRIBUTE = RequestIdFilter.class.getName() + ".requestId";
    static final String MDC_KEY = "request_id";
    static final String UNMATCHED_ROUTE = "unmatched";

    private static final Logger log = LoggerFactory.getLogger("detector.admin.web.access");

    private final Clock clock;
    private final Random random;

    public RequestIdFilter() {
        this(Clock.systemUTC(), new SecureRandom());
    }

    RequestIdFilter(Clock clock, Random random) {
        this.clock = clock;
        this.random = random;
    }

    /** Identyfikator bieżącego żądania (do stron błędów i toastów). */
    public static String of(HttpServletRequest request) {
        Object id = request.getAttribute(ATTRIBUTE);
        return id == null ? null : id.toString();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String id = RequestIds.accept(request.getHeader(HEADER))
                .orElseGet(() -> RequestIds.uuidV7(clock.millis(), random).toString());
        request.setAttribute(ATTRIBUTE, id);
        response.setHeader(HEADER, id);
        MDC.put(MDC_KEY, id);
        long start = System.nanoTime();
        boolean failed = true;
        try {
            chain.doFilter(request, response);
            failed = false;
        } finally {
            logRequest(request, failed ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR : response.getStatus(), start);
            MDC.remove(MDC_KEY);
        }
    }

    private void logRequest(HttpServletRequest request, int status, long start) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String route = pattern == null ? UNMATCHED_ROUTE : pattern.toString();
        Level level = route.startsWith("/actuator") ? Level.DEBUG : Level.INFO;
        log.atLevel(level).addKeyValue("event", "http_request")
                .addKeyValue("http_method", request.getMethod())
                .addKeyValue("route", route)
                .addKeyValue("status", status)
                .addKeyValue("duration_ms", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start))
                .addKeyValue("htmx", request.getHeader("HX-Request") != null)
                .log("{} {} {}", request.getMethod(), route, status);
    }
}
