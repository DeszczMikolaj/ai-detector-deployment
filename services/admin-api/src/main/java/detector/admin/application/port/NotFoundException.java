package detector.admin.application.port;

/** Obiekt o podanym identyfikatorze nie istnieje — web-errors odpowiada 404. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String what, Object id) {
        super(what + " " + id + " nie istnieje");
    }
}
