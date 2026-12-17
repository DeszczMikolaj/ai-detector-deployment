package detector.admin.web.error;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.NotFoundException;
import detector.admin.application.port.ValidationException;
import detector.admin.web.http.RequestIdFilter;
import detector.admin.web.ui.LayoutAdvice;
import detector.admin.web.ui.Texts;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;

/**
 * Mapowanie wyjątków na odpowiedzi panelu (A2, {@code web-errors}): {@link ValidationException} → 422,
 * {@link ConflictException} → 409, {@link NotFoundException} → 404, {@link ViewUnavailableException} → 503, wyjątki
 * Spring MVC → ich status, reszta → 500. Żądanie htmx dostaje toast doklejany do {@code #toasts}
 * ({@code HX-Retarget}, {@code HX-Reswap}), pełne żądanie — stronę błędu. Obie postacie pokazują {@code request_id};
 * treść wyjątku 5xx trafia tylko do logu.
 */
@ControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class ErrorAdvice {

    private static final Logger log = LoggerFactory.getLogger(ErrorAdvice.class);

    private final Texts texts;
    private final LayoutAdvice layout;

    public ErrorAdvice(Texts texts, LayoutAdvice layout) {
        this.texts = texts;
        this.layout = layout;
    }

    @ExceptionHandler(ValidationException.class)
    ModelAndView validation(ValidationException e, HttpServletRequest request, HttpServletResponse response) {
        List<String> details = e.violations().stream()
                .map(v -> texts.get("error.violation", v.field(), v.code())).toList();
        return render(HttpStatus.UNPROCESSABLE_CONTENT, "error.422", details, request, response);
    }

    @ExceptionHandler(ConflictException.class)
    ModelAndView conflict(ConflictException e, HttpServletRequest request, HttpServletResponse response) {
        return render(HttpStatus.CONFLICT, "error.409." + e.code(), List.of(), request, response);
    }

    @ExceptionHandler(NotFoundException.class)
    ModelAndView notFound(NotFoundException e, HttpServletRequest request, HttpServletResponse response) {
        return render(HttpStatus.NOT_FOUND, "error.404", List.of(), request, response);
    }

    @ExceptionHandler(ViewUnavailableException.class)
    ModelAndView unavailable(ViewUnavailableException e, HttpServletRequest request, HttpServletResponse response) {
        log.atWarn().addKeyValue("event", "view_unavailable").log(e.getMessage());
        return render(HttpStatus.SERVICE_UNAVAILABLE, "error.503", List.of(), request, response);
    }

    @ExceptionHandler(Exception.class)
    ModelAndView other(Exception e, HttpServletRequest request, HttpServletResponse response) {
        if (e instanceof ErrorResponse spring && spring.getStatusCode().value() < 500) {
            HttpStatus status = HttpStatus.resolve(spring.getStatusCode().value());
            String key = status == HttpStatus.NOT_FOUND ? "error.404" : "error.4xx";
            return render(status == null ? HttpStatus.BAD_REQUEST : status, key, List.of(), request, response);
        }
        // Bez treści wyjątku i bez stosu z komunikatami: wyjątki bibliotek potrafią cytować dane wejściowe, a tekst
        // próbek nie może trafić do logów (ADR-0006). Typ, miejsce i request_id (MDC) wystarczą do diagnozy.
        log.atError().addKeyValue("event", "web_error")
                .addKeyValue("exception_type", e.getClass().getName())
                .addKeyValue("origin", origin(e))
                .log("Nieobsłużony wyjątek w panelu: {}", e.getClass().getSimpleName());
        return render(HttpStatus.INTERNAL_SERVER_ERROR, "error.500", List.of(), request, response);
    }

    /** Błąd znany tylko z kodu HTTP ({@link FilterErrorController}). */
    ModelAndView forStatus(HttpStatus status, HttpServletRequest request, HttpServletResponse response) {
        return render(status, "error." + status.value(), List.of(), request, response);
    }

    private ModelAndView render(HttpStatus status, String key, List<String> details, HttpServletRequest request,
                                HttpServletResponse response) {
        String messageKey = hasMessage(key) ? key
                : hasMessage("error." + status.value()) ? "error." + status.value()
                : "error." + (status.is4xxClientError() ? "4xx" : "500");
        var error = new ErrorView(status.value(), texts.get(messageKey + ".title"), texts.get(messageKey),
                details, RequestIdFilter.of(request));
        boolean htmx = request.getHeader("HX-Request") != null;
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Vary", "HX-Request");
        if (htmx) {
            response.setHeader("HX-Retarget", "#toasts");
            response.setHeader("HX-Reswap", "beforeend");
        }
        var mav = new ModelAndView(htmx ? "error/toast" : "error/page",
                Map.of("error", error, "layout", layout.layout(request)));
        mav.setStatus(status);
        return mav;
    }

    /** Pierwsza ramka stosu z kodu aplikacji (albo pierwsza w ogóle) — bez komunikatów wyjątków. */
    static String origin(Throwable e) {
        StackTraceElement[] stack = e.getStackTrace();
        for (StackTraceElement frame : stack) {
            if (frame.getClassName().startsWith("detector.")) {
                return frame.getClassName() + "." + frame.getMethodName() + ":" + frame.getLineNumber();
            }
        }
        return stack.length == 0 ? "unknown"
                : stack[0].getClassName() + "." + stack[0].getMethodName() + ":" + stack[0].getLineNumber();
    }

    private boolean hasMessage(String key) {
        try {
            texts.get(key);
            return true;
        } catch (org.springframework.context.NoSuchMessageException e) {
            return false;
        }
    }
}
