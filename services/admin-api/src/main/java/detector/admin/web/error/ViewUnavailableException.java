package detector.admin.web.error;

/** Widok nie ma realizacji portu w tym profilu (np. domyślny profil przed R03/P09) — odpowiedź 503. */
public class ViewUnavailableException extends RuntimeException {

    public ViewUnavailableException(String port) {
        super("Brak realizacji portu " + port);
    }
}
