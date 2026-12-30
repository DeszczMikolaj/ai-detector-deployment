package detector.admin.aws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import detector.admin.events.QueueMessage;
import detector.admin.events.QueueUnavailableException;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlResponse;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;
import software.amazon.awssdk.services.sqs.model.SqsException;

class SqsMessageQueueTest {

    private static final String URL = "https://sqs.eu-north-1.amazonaws.com/123/ai-text-detector-inference-log";

    private final SqsClient sqs = mock(SqsClient.class);
    private final SqsMessageQueue queue = new SqsMessageQueue(sqs, "ai-text-detector-inference-log");

    @Test
    void receivesWithLongPollingAndResolvesTheUrlOnce() {
        when(sqs.getQueueUrl(any(GetQueueUrlRequest.class))).thenReturn(GetQueueUrlResponse.builder().queueUrl(URL).build());
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenReturn(ReceiveMessageResponse.builder()
                .messages(Message.builder().messageId("id-1").body("{}").receiptHandle("rh-1")
                        .attributes(Map.of(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT, "3")).build())
                .build());

        assertThat(queue.receive(10, Duration.ofSeconds(20))).containsExactly(new QueueMessage("id-1", "{}", "rh-1", 3));
        queue.receive(10, Duration.ofSeconds(20));

        ArgumentCaptor<ReceiveMessageRequest> request = ArgumentCaptor.forClass(ReceiveMessageRequest.class);
        verify(sqs, times(2)).receiveMessage(request.capture());
        assertThat(request.getValue().queueUrl()).isEqualTo(URL);
        assertThat(request.getValue().maxNumberOfMessages()).isEqualTo(10);
        assertThat(request.getValue().waitTimeSeconds()).isEqualTo(20);
        verify(sqs, times(1)).getQueueUrl(any(GetQueueUrlRequest.class));
    }

    @Test
    void missingReceiveCountIsZero() {
        when(sqs.getQueueUrl(any(GetQueueUrlRequest.class))).thenReturn(GetQueueUrlResponse.builder().queueUrl(URL).build());
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenReturn(ReceiveMessageResponse.builder()
                .messages(Message.builder().messageId("id-1").body("{}").receiptHandle("rh-1").build()).build());

        assertThat(queue.receive(1, Duration.ZERO)).extracting(QueueMessage::receiveCount).containsExactly(0);
    }

    @Test
    void deletesByReceiptHandle() {
        when(sqs.getQueueUrl(any(GetQueueUrlRequest.class))).thenReturn(GetQueueUrlResponse.builder().queueUrl(URL).build());

        queue.delete(new QueueMessage("id-1", "{}", "rh-1", 1));

        ArgumentCaptor<DeleteMessageRequest> request = ArgumentCaptor.forClass(DeleteMessageRequest.class);
        verify(sqs).deleteMessage(request.capture());
        assertThat(request.getValue().queueUrl()).isEqualTo(URL);
        assertThat(request.getValue().receiptHandle()).isEqualTo("rh-1");
    }

    @Test
    void accessDeniedBecomesQueueUnavailable() {
        when(sqs.getQueueUrl(any(GetQueueUrlRequest.class)))
                .thenThrow(SqsException.builder().message("AccessDenied").statusCode(403).build());

        assertThatThrownBy(() -> queue.receive(10, Duration.ofSeconds(20)))
                .isInstanceOf(QueueUnavailableException.class).hasMessageContaining("ai-text-detector-inference-log");
        assertThatThrownBy(() -> queue.delete(new QueueMessage("id-1", "{}", "rh-1", 1)))
                .isInstanceOf(QueueUnavailableException.class);
    }
}
