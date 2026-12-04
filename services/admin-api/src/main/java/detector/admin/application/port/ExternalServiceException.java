package detector.admin.application.port;

/**
 * Błąd usługi zewnętrznej (AWS) zgłaszany przez adaptery portów. Wywołujący obsługują jeden typ wyjątku,
 * bez zależności od klas SDK.
 */
public class ExternalServiceException extends RuntimeException {

    public ExternalServiceException(String message) {
        super(message);
    }

    public ExternalServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
