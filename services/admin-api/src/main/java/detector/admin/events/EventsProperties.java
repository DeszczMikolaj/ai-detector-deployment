package detector.admin.events;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Konsumenci kolejek ({@code detector.events.*}, moduł event-consumers, R07).
 *
 * @param inferenceLog konsument logu ocen
 */
@ConfigurationProperties("detector.events")
public record EventsProperties(Consumer inferenceLog) {

    /**
     * @param enabled      {@code false} (domyślnie, praca lokalna i testy); na EC2 {@code true} — wymaga
     *                     {@code detector.aws.enabled=true} i uprawnienia {@code ConsumeInferenceLog} roli instancji
     * @param queueName    nazwa kolejki SQS; adres ustala {@code GetQueueUrl} przy pierwszym odbiorze
     * @param maxMessages  wiadomości na jeden odbiór (SQS: najwyżej 10)
     * @param pollWait     long polling: jak długo czekać na pierwszą wiadomość (SQS: najwyżej 20 s)
     * @param errorBackoff przerwa po błędzie kolejki albo bazy
     */
    public record Consumer(boolean enabled, String queueName, int maxMessages, Duration pollWait,
                           Duration errorBackoff) {
    }
}
