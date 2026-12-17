package detector.admin.web.ui;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Token CSRF do meta tagów (nagłówek żądań htmx w {@code admin.js}) i ukrytych pól formularzy. Spring Security (M08)
 * wystawia token jako atrybut żądania {@code _csrf}; do czasu M08 atrybutu nie ma, a widoki renderują się bez tokenu.
 * Odczyt przez metody {@code getHeaderName/getParameterName/getToken}, bo P05 nie dodaje zależności od Spring Security
 * — po M08 można to zastąpić typem {@code CsrfToken}.
 */
public record CsrfMeta(String headerName, String parameterName, String token) {

    static final String REQUEST_ATTRIBUTE = "_csrf";

    public static Optional<CsrfMeta> from(HttpServletRequest request) {
        Object token = request.getAttribute(REQUEST_ATTRIBUTE);
        if (token == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new CsrfMeta(call(token, "getHeaderName"), call(token, "getParameterName"),
                    call(token, "getToken")));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Atrybut _csrf nie jest tokenem CSRF: " + token.getClass().getName(), e);
        }
    }

    private static String call(Object target, String method) throws ReflectiveOperationException {
        Method m = target.getClass().getMethod(method);
        m.setAccessible(true);
        Object value = m.invoke(target);
        if (!(value instanceof String s) || s.isBlank()) {
            throw new NoSuchMethodException(method + " zwraca pustą wartość");
        }
        return s;
    }
}
