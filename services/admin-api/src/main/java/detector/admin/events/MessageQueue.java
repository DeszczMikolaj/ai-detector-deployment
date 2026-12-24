package detector.admin.events;

import java.time.Duration;
import java.util.List;

/**
 * Kolejka z dostarczaniem „co najmniej raz”: odebrana wiadomość wraca po czasie widoczności, dopóki konsument jej
 * nie usunie. Implementacja produkcyjna: {@code detector.admin.aws.SqsMessageQueue}.
 */
public interface MessageQueue {

    /**
     * Odbiera do {@code max} wiadomości, czekając na pierwszą najwyżej {@code wait} (long polling).
     *
     * @throws QueueUnavailableException gdy kolejka nie odpowiada albo odmawia dostępu
     */
    List<QueueMessage> receive(int max, Duration wait);

    /** Usuwa przetworzoną wiadomość; po usunięciu kolejka już jej nie dostarczy. */
    void delete(QueueMessage message);
}
