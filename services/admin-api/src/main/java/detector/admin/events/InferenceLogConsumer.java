package detector.admin.events;

import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Konsument kolejki {@code inference-log} (moduł event-consumers, R07; etap IV, rys. 25). Jeden wątek odbiera
 * wiadomości long pollingiem, sprawdza je ({@link InferenceLogParser}), zapisuje ({@link InferenceLogStore}) i dopiero
 * po zapisie usuwa z kolejki. Duplikat też jest usuwany, bo wiersz już jest w bazie.
 *
 * <p>Wiadomości niezgodnej z kontraktem albo odrzuconej przez ograniczenia tabeli nie usuwamy: wraca po czasie
 * widoczności, a po 5 odbiorach SQS przenosi ją do DLQ (alarm). Przy niedostępnej kolejce albo bazie konsument
 * czeka {@code errorBackoff} i ponawia — nic nie ginie, bo wiadomości zostają w kolejce. W logach nigdy nie ma
 * treści wiadomości (ADR-0006), tylko jej identyfikator, numer odbioru i powód.
 */
public class InferenceLogConsumer implements SmartLifecycle {

    /** Wynik jednego odbioru — dla testów i logu. */
    public record Poll(int received, int stored, int duplicates, int invalid, boolean failed) {
    }

    private static final Logger log = LoggerFactory.getLogger(InferenceLogConsumer.class);

    private final MessageQueue queue;
    private final InferenceLogParser parser;
    private final InferenceLogStore store;
    private final int maxMessages;
    private final Duration wait;
    private final Duration errorBackoff;
    private volatile boolean running;
    private volatile CountDownLatch stopSignal = new CountDownLatch(0);
    private Thread worker;

    public InferenceLogConsumer(MessageQueue queue, InferenceLogParser parser, InferenceLogStore store,
                                int maxMessages, Duration wait, Duration errorBackoff) {
        this.queue = queue;
        this.parser = parser;
        this.store = store;
        this.maxMessages = maxMessages;
        this.wait = wait;
        this.errorBackoff = errorBackoff;
    }

    /** Jeden odbiór i przetworzenie odebranych wiadomości. Przy awarii bazy przerywa, żeby nie tracić odbiorów. */
    public Poll pollOnce() {
        List<QueueMessage> messages;
        try {
            messages = queue.receive(maxMessages, wait);
        } catch (QueueUnavailableException e) {
            log.atWarn().addKeyValue("event", "inference_log_queue_unavailable")
                    .log("Kolejka inference-log niedostępna: {}", e.getMessage());
            return new Poll(0, 0, 0, 0, true);
        }
        int stored = 0;
        int duplicates = 0;
        int invalid = 0;
        for (QueueMessage message : messages) {
            try {
                InferenceLogMessage entry = parser.parse(message.body());
                if (store.insert(entry) == InferenceLogStore.Outcome.STORED) {
                    stored++;
                } else {
                    duplicates++;
                }
            } catch (InvalidMessageException e) {
                invalid++;
                logInvalid(message, e.getMessage());
                continue;
            } catch (DataIntegrityViolationException e) {
                invalid++;
                logInvalid(message, "odrzucona przez ograniczenie tabeli (SQLSTATE " + sqlState(e) + ")");
                continue;
            } catch (DataAccessException e) {
                log.atError().addKeyValue("event", "inference_log_store_failed")
                        .addKeyValue("sqlstate", sqlState(e))
                        .log("Zapis logu ocen nieudany — wiadomości zostają w kolejce");
                return new Poll(messages.size(), stored, duplicates, invalid, true);
            }
            delete(message);
        }
        if (!messages.isEmpty()) {
            log.atDebug().addKeyValue("event", "inference_log_batch").addKeyValue("received", messages.size())
                    .addKeyValue("stored", stored).addKeyValue("duplicates", duplicates)
                    .addKeyValue("invalid", invalid).log("Odebrano wiadomości logu ocen");
        }
        return new Poll(messages.size(), stored, duplicates, invalid, false);
    }

    private void delete(QueueMessage message) {
        try {
            queue.delete(message);
        } catch (QueueUnavailableException e) {
            // Wiadomość wróci po czasie widoczności i trafi na klucz główny jako duplikat.
            log.atWarn().addKeyValue("event", "inference_log_delete_failed").addKeyValue("message_id", message.id())
                    .log("Nie usunięto zapisanej wiadomości: {}", e.getMessage());
        }
    }

    private static void logInvalid(QueueMessage message, String reason) {
        log.atWarn().addKeyValue("event", "inference_log_message_invalid").addKeyValue("message_id", message.id())
                .addKeyValue("receive_count", message.receiveCount()).addKeyValue("reason", reason)
                .log("Wiadomość logu ocen niezgodna z kontraktem — zostaje w kolejce (DLQ po 5 odbiorach): {}", reason);
    }

    private static String sqlState(DataAccessException e) {
        return e.getMostSpecificCause() instanceof SQLException sql ? sql.getSQLState() : "brak";
    }

    private void loop() {
        while (running) {
            Poll poll = pollOnce();
            if (poll.failed() && running) {
                try {
                    // Przerwa po błędzie; stop() budzi wątek od razu.
                    stopSignal.await(errorBackoff.toMillis(), TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        stopSignal = new CountDownLatch(1);
        worker = Thread.ofPlatform().name("inference-log-consumer").daemon().start(this::loop);
        log.atInfo().addKeyValue("event", "inference_log_consumer_started").log("Konsument inference-log działa");
    }

    /**
     * Kończy po bieżącym odbiorze (najwyżej {@code wait}), bez przerywania wywołania SDK w trakcie; przerwę po błędzie
     * kończy od razu. Wątek, który nie skończy w czasie {@code wait} + 5 s, jest przerywany. Spring czeka do 30 s.
     */
    @Override
    public synchronized void stop() {
        running = false;
        stopSignal.countDown();
        if (worker != null) {
            try {
                worker.join(wait.plusSeconds(5).toMillis());
                worker.interrupt();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            worker = null;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
