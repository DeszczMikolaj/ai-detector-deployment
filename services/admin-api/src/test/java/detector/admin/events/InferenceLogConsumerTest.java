package detector.admin.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

/** Awarie kolejki i bazy oraz cykl życia wątku konsumenta; przepływ na prawdziwej bazie: InferenceLogStoreTest. */
class InferenceLogConsumerTest {

    private final InferenceLogStore store = mock(InferenceLogStore.class);
    private final InMemoryQueue queue = new InMemoryQueue();

    private InferenceLogConsumer consumer(MessageQueue queue) {
        return new InferenceLogConsumer(queue, InferenceLogFixtures.PARSER, store, 10, Duration.ZERO,
                Duration.ofMillis(10));
    }

    @Test
    void unavailableQueueIsAFailureWithoutTouchingTheDatabase() {
        queue.failWith(new QueueUnavailableException("AccessDenied", null));

        assertThat(consumer(queue).pollOnce()).isEqualTo(new InferenceLogConsumer.Poll(0, 0, 0, 0, true));
        verifyNoInteractions(store);
    }

    @Test
    void databaseOutageKeepsTheMessagesInTheQueue() {
        when(store.insert(any())).thenThrow(new DataAccessResourceFailureException("connection refused"));
        queue.send(InferenceLogFixtures.read("evaluated-whole.json"));
        queue.send(InferenceLogFixtures.read("evaluated-windows-ood.json"));

        assertThat(consumer(queue).pollOnce()).isEqualTo(new InferenceLogConsumer.Poll(2, 0, 0, 0, true));
        assertThat(queue.deleted()).isEmpty();
        assertThat(queue.remaining()).isEqualTo(2);
    }

    @Test
    void failedDeleteDoesNotFailThePoll() {
        when(store.insert(any())).thenReturn(InferenceLogStore.Outcome.STORED);
        MessageQueue failingDelete = new MessageQueue() {
            @Override
            public List<QueueMessage> receive(int max, Duration wait) {
                return List.of(new QueueMessage("m0", InferenceLogFixtures.read("evaluated-whole.json"), "rh", 1));
            }

            @Override
            public void delete(QueueMessage message) {
                throw new QueueUnavailableException("timeout", null);
            }
        };

        assertThat(consumer(failingDelete).pollOnce()).isEqualTo(new InferenceLogConsumer.Poll(1, 1, 0, 0, false));
    }

    @Test
    void startPollsInTheBackgroundAndStopEndsTheThread() throws InterruptedException {
        AtomicInteger polls = new AtomicInteger();
        CountDownLatch polled = new CountDownLatch(3);
        MessageQueue slowEmpty = new MessageQueue() {
            @Override
            public List<QueueMessage> receive(int max, Duration wait) {
                polls.incrementAndGet();
                polled.countDown();
                try {
                    Thread.sleep(5);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return List.of();
            }

            @Override
            public void delete(QueueMessage message) {
            }
        };
        InferenceLogConsumer consumer = consumer(slowEmpty);

        consumer.start();
        consumer.start();  // drugi start niczego nie zmienia
        assertThat(consumer.isRunning()).isTrue();
        assertThat(polled.await(5, TimeUnit.SECONDS)).isTrue();
        consumer.stop();

        assertThat(consumer.isRunning()).isFalse();
        int after = polls.get();
        Thread.sleep(50);
        assertThat(polls.get()).isEqualTo(after);
    }

    @Test
    void failingQueueBacksOffAndStopEndsTheBackoffAtOnce() throws InterruptedException {
        queue.failWith(new QueueUnavailableException("AccessDenied", null));
        InferenceLogConsumer consumer = new InferenceLogConsumer(queue, InferenceLogFixtures.PARSER, store, 10,
                Duration.ZERO, Duration.ofMinutes(10));

        consumer.start();
        Thread.sleep(50);
        long started = System.nanoTime();
        consumer.stop();

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
        assertThat(consumer.isRunning()).isFalse();
    }
}
