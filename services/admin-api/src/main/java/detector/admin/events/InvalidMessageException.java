package detector.admin.events;

/**
 * Wiadomość niezgodna z kontraktem. Komunikat opisuje pole i regułę, nigdy nie zawiera treści wiadomości.
 * Konsument nie usuwa takiej wiadomości, więc po 5 odbiorach trafia ona do DLQ (alarm CloudWatch).
 */
public class InvalidMessageException extends RuntimeException {

    public InvalidMessageException(String message) {
        super(message);
    }
}
