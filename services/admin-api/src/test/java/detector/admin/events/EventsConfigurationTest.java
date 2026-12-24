package detector.admin.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlResponse;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

/** Konsument powstaje tylko po włączeniu, a wartości z application.yaml wiążą się z rekordem ustawień. */
class EventsConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(EventsConfiguration.class)
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
            .withBean(SqsClient.class, EventsConfigurationTest::idleSqs);

    private static SqsClient idleSqs() {
        SqsClient sqs = mock(SqsClient.class);
        when(sqs.getQueueUrl(any(GetQueueUrlRequest.class)))
                .thenReturn(GetQueueUrlResponse.builder().queueUrl("https://sqs.example/q").build());
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenAnswer(invocation -> {
            Thread.sleep(20);
            return ReceiveMessageResponse.builder().build();
        });
        return sqs;
    }

    @Test
    void disabledByDefault() {
        runner.run(context -> assertThat(context).doesNotHaveBean(InferenceLogConsumer.class));
    }

    @Test
    void enabledConsumerStartsWithSettingsFromApplicationYaml() {
        runner.withPropertyValues("detector.events.inference-log.enabled=true").run(context -> {
            assertThat(context).hasSingleBean(InferenceLogConsumer.class);
            assertThat(context.getBean(InferenceLogConsumer.class).isRunning()).isTrue();
            EventsProperties.Consumer config = context.getBean(EventsProperties.class).inferenceLog();
            assertThat(config.queueName()).isEqualTo("ai-text-detector-inference-log");
            assertThat(config.maxMessages()).isEqualTo(10);
            assertThat(config.pollWait()).isEqualTo(Duration.ofSeconds(20));
            assertThat(config.errorBackoff()).isEqualTo(Duration.ofSeconds(30));
        });
    }
}
