package detector.admin.events;

import detector.admin.aws.SqsMessageQueue;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import software.amazon.awssdk.services.sqs.SqsClient;

/**
 * Konsument logu ocen — tylko przy {@code detector.events.inference-log.enabled=true} (EC2, razem
 * z {@code detector.aws.enabled=true}, które dostarcza klienta SQS).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EventsProperties.class)
@ConditionalOnProperty(prefix = "detector.events.inference-log", name = "enabled", havingValue = "true")
public class EventsConfiguration {

    @Bean
    InferenceLogStore inferenceLogStore(JdbcTemplate jdbc) {
        return new InferenceLogStore(jdbc);
    }

    @Bean
    InferenceLogConsumer inferenceLogConsumer(SqsClient sqs, InferenceLogStore store, EventsProperties properties) {
        EventsProperties.Consumer config = properties.inferenceLog();
        return new InferenceLogConsumer(new SqsMessageQueue(sqs, config.queueName()),
                new InferenceLogParser(store::featureNames), store, config.maxMessages(), config.pollWait(),
                config.errorBackoff());
    }
}
