package detector.admin.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.ForwardedHeaderFilter;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Sekret bramy (ADR-0027 pkt 3c; zakres przeniesiony z M08 do #46): przy włączonej bramie admin-api przyjmuje tylko
 * żądania z poprawnym nagłówkiem {@code X-Gateway-Verify}, który dodaje Worker {@code admin}. Inne → 403.
 *
 * <ul>
 *   <li>porównanie w stałym czasie ze wszystkimi wartościami (dwie na czas rotacji), bez wczesnego wyjścia,</li>
 *   <li>{@code X-Forwarded-For/Host/Proto} są brane pod uwagę <b>tylko</b> po poprawnym sekrecie — brama nadpisuje je
 *       ({@code X-Forwarded-For} = {@code CF-Connecting-IP}), więc blokada (login, IP) z U-07 widzi adres użytkownika,
 *       a nie da się jej oszukać nagłówkiem wysłanym z pominięciem bramy,</li>
 *   <li>wyjątek: {@code GET /actuator/health} — status (bez szczegółów) dla deployu i Compose na instancji,</li>
 *   <li>sekret nigdy nie trafia do logów.</li>
 * </ul>
 * Działa przed Spring Security, ale po identyfikatorze żądania i nagłówkach bezpieczeństwa, więc odpowiedź 403 też je ma.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class GatewayVerifyFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Gateway-Verify";
    static final String HEALTH = "/actuator/health";
    private static final Logger log = LoggerFactory.getLogger(GatewayVerifyFilter.class);

    private final boolean enabled;
    private final List<byte[]> secrets;
    private final ForwardedHeaderFilter forwarded = new ForwardedHeaderFilter();

    public GatewayVerifyFilter(GatewayProperties properties) {
        this.enabled = properties.enabled();
        this.secrets = properties.secrets().stream().map(s -> s.getBytes(StandardCharsets.UTF_8)).toList();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!enabled || isHealthCheck(request)) {
            chain.doFilter(request, response);
            return;
        }
        if (!matches(request.getHeader(HEADER))) {
            log.atWarn().addKeyValue("event", "gateway_verify_rejected").addKeyValue("path", request.getRequestURI())
                    .addKeyValue("remote_addr", request.getRemoteAddr())
                    .log("Żądanie z pominięciem bramy albo ze złym sekretem bramy");
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write("Forbidden");
            return;
        }
        forwarded.doFilter(request, response, chain);
    }

    /** Tylko proste ścieżki health: bez {@code ..}, {@code ;} i kodowania procentowego, żeby nie obejść filtra ścieżką. */
    static boolean isHealthCheck(HttpServletRequest request) {
        String uri = request.getRequestURI();
        boolean health = uri.equals(HEALTH) || uri.startsWith(HEALTH + "/");
        return health && "GET".equals(request.getMethod())
                && !uri.contains("..") && !uri.contains(";") && !uri.contains("%");
    }

    private boolean matches(String given) {
        if (given == null || given.isEmpty()) {
            return false;
        }
        byte[] value = given.getBytes(StandardCharsets.UTF_8);
        boolean match = false;
        for (byte[] secret : secrets) {
            match |= MessageDigest.isEqual(value, secret);
        }
        return match;
    }
}
