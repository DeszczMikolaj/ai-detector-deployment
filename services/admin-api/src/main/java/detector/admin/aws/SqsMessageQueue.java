package detector.admin.aws;

import detector.admin.events.MessageQueue;
import detector.admin.events.QueueMessage;
import detector.admin.events.QueueUnavailableException;
import java.time.Duration;
import java.util.List;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

/**
 * {@link MessageQueue} na SQS. Adres kolejki ustala {@code GetQueueUrl} przy pierwszym użyciu (nazwa z konfiguracji,
 * jak nazwy bucketa i kolejek Batch), więc brak uprawnień albo kolejki nie blokuje startu aplikacji — konsument
 * zgłasza błąd w logu i ponawia. Każdy błąd SDK, także {@code AccessDenied}, staje się
 * {@link QueueUnavailableException}.
 */
public class SqsMessageQueue implements MessageQueue {

    private final SqsClient sqs;
    private final String queueName;
    private volatile String queueUrl;

    public SqsMessageQueue(SqsClient sqs, String queueName) {
        this.sqs = sqs;
        this.queueName = queueName;
    }

    @Override
    public List<QueueMessage> receive(int max, Duration wait) {
        try {
            return sqs.receiveMessage(ReceiveMessageRequest.builder()
                            .queueUrl(url())
                            .maxNumberOfMessages(max)
                            .waitTimeSeconds((int) wait.toSeconds())
                            .messageSystemAttributeNames(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT)
                            .build())
                    .messages().stream()
                    .map(m -> new QueueMessage(m.messageId(), m.body(), m.receiptHandle(), receiveCount(
                            m.attributes().get(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT))))
                    .toList();
        } catch (SdkException e) {
            throw new QueueUnavailableException("odbiór z " + queueName + ": " + e.getMessage(), e);
        }
    }

    @Override
    public void delete(QueueMessage message) {
        try {
            sqs.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(url())
                    .receiptHandle(message.receiptHandle())
                    .build());
        } catch (SdkException e) {
            throw new QueueUnavailableException("usunięcie z " + queueName + ": " + e.getMessage(), e);
        }
    }

    private String url() {
        String url = queueUrl;
        if (url == null) {
            url = sqs.getQueueUrl(GetQueueUrlRequest.builder().queueName(queueName).build()).queueUrl();
            queueUrl = url;
        }
        return url;
    }

    private static int receiveCount(String value) {
        try {
            return value == null ? 0 : Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
