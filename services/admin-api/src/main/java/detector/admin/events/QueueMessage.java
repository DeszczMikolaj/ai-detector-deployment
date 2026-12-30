package detector.admin.events;

import java.util.Objects;

/**
 * Wiadomość odebrana z kolejki.
 *
 * @param id            identyfikator wiadomości nadany przez kolejkę (do logów; treści nie logujemy)
 * @param body          treść, czyli dokument JSON kontraktu
 * @param receiptHandle uchwyt odbioru potrzebny do usunięcia wiadomości
 * @param receiveCount  który to odbiór tej wiadomości; po 5 odbiorach SQS przenosi ją do DLQ
 */
public record QueueMessage(String id, String body, String receiptHandle, int receiveCount) {

    public QueueMessage {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(receiptHandle, "receiptHandle");
    }
}
