package detector.admin.events;

/** Kolejka nie odpowiada albo odmawia dostępu (np. brak uprawnień roli instancji). Konsument czeka i ponawia. */
public class QueueUnavailableException extends RuntimeException {

    public QueueUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
