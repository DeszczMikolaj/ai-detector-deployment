package detector.admin.web.error;

import org.springframework.beans.factory.ObjectProvider;

/** Widok nie ma realizacji portu w tym profilu (np. domyślny profil przed R03/P09) — odpowiedź 503. */
public class ViewUnavailableException extends RuntimeException {

    public ViewUnavailableException(String port) {
        super("Brak realizacji portu " + port);
    }

    /** Realizacja portu albo 503 — kontrolery widoków startują także bez niej (profil domyślny przed P09). */
    public static <T> T require(ObjectProvider<T> provider, Class<T> port) {
        T value = provider.getIfAvailable();
        if (value == null) {
            throw new ViewUnavailableException(port.getSimpleName());
        }
        return value;
    }
}
