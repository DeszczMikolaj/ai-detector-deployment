package detector.admin.events;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Kolejka w pamięci do testów konsumenta: odebrana i nieusunięta wiadomość wraca przy następnym odbiorze
 * z większym licznikiem odbiorów, jak w SQS po czasie widoczności.
 */
final class InMemoryQueue implements MessageQueue {

    private final Map<String, QueueMessage> messages = new LinkedHashMap<>();
    private final List<String> deleted = new ArrayList<>();
    private RuntimeException failure;
    private int next;

    void send(String body) {
        String id = "m" + next++;
        messages.put(id, new QueueMessage(id, body, "rh-" + id, 0));
    }

    void failWith(RuntimeException e) {
        failure = e;
    }

    List<String> deleted() {
        return deleted;
    }

    int remaining() {
        return messages.size();
    }

    @Override
    public List<QueueMessage> receive(int max, Duration wait) {
        if (failure != null) {
            throw failure;
        }
        List<QueueMessage> batch = new ArrayList<>();
        for (QueueMessage m : List.copyOf(messages.values())) {
            if (batch.size() == max) {
                break;
            }
            QueueMessage received = new QueueMessage(m.id(), m.body(), m.receiptHandle(), m.receiveCount() + 1);
            messages.put(m.id(), received);
            batch.add(received);
        }
        return batch;
    }

    @Override
    public void delete(QueueMessage message) {
        if (messages.remove(message.id()) != null) {
            deleted.add(message.id());
        }
    }
}
