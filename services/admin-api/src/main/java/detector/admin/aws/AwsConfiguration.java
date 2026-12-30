package detector.admin.aws;

import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.batch.BatchClient;
import software.amazon.awssdk.services.ec2.Ec2Client;
import software.amazon.awssdk.services.ecr.EcrClient;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.sqs.SqsClient;

/**
 * Wybór adapterów portów AWS. {@code detector.aws.enabled=true}: klienci SDK z domyślnym łańcuchem poświadczeń
 * (na EC2 — rola instancji, lokalnie — {@code aws login}). W przeciwnym razie {@link AwsDisabledAdapter}.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AwsProperties.class)
public class AwsConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "detector.aws", name = "enabled", havingValue = "true")
    static class Enabled {

        @Bean
        BatchClient batchClient(AwsProperties properties) {
            return BatchClient.builder()
                    .region(Region.of(properties.region()))
                    .httpClientBuilder(UrlConnectionHttpClient.builder())
                    .overrideConfiguration(overrides(properties))
                    .build();
        }

        @Bean
        S3Client s3Client(AwsProperties properties) {
            return S3Client.builder()
                    .region(Region.of(properties.region()))
                    .httpClientBuilder(UrlConnectionHttpClient.builder())
                    .overrideConfiguration(overrides(properties))
                    .build();
        }

        /** Odczyt gniazda do {@code invokeTimeout}: test dymny czeka na zimny start nowej wersji. */
        @Bean
        LambdaClient lambdaClient(AwsProperties properties) {
            return LambdaClient.builder()
                    .region(Region.of(properties.region()))
                    .httpClientBuilder(UrlConnectionHttpClient.builder().socketTimeout(properties.invokeTimeout()))
                    .overrideConfiguration(overrides(properties))
                    .build();
        }

        /** Odczyt gniazda dłuższy niż long polling (do 20 s), żeby oczekiwanie na wiadomość nie kończyło się błędem. */
        @Bean
        SqsClient sqsClient(AwsProperties properties) {
            return SqsClient.builder()
                    .region(Region.of(properties.region()))
                    .httpClientBuilder(UrlConnectionHttpClient.builder().socketTimeout(Duration.ofSeconds(25)))
                    .overrideConfiguration(overrides(properties))
                    .build();
        }

        @Bean
        EcrClient ecrClient(AwsProperties properties) {
            return EcrClient.builder()
                    .region(Region.of(properties.region()))
                    .httpClientBuilder(UrlConnectionHttpClient.builder())
                    .overrideConfiguration(overrides(properties))
                    .build();
        }

        @Bean
        Ec2Client ec2Client(AwsProperties properties) {
            return Ec2Client.builder()
                    .region(Region.of(properties.region()))
                    .httpClientBuilder(UrlConnectionHttpClient.builder())
                    .overrideConfiguration(overrides(properties))
                    .build();
        }

        @Bean
        Ec2InstanceControlAdapter instanceControlAdapter(Ec2Client ec2Client, AwsProperties properties) {
            return new Ec2InstanceControlAdapter(ec2Client, properties);
        }

        @Bean
        AwsBatchJobAdapter batchJobAdapter(BatchClient batchClient, AwsProperties properties) {
            return new AwsBatchJobAdapter(batchClient, properties);
        }

        @Bean
        S3ArtifactStoreAdapter artifactStoreAdapter(S3Client s3Client, AwsProperties properties) {
            return new S3ArtifactStoreAdapter(s3Client, properties);
        }

        @Bean
        LambdaChampionAliasAdapter championAliasAdapter(LambdaClient lambdaClient, AwsProperties properties) {
            return new LambdaChampionAliasAdapter(lambdaClient, properties);
        }

        @Bean
        LambdaReleaseClient inferenceReleaseClient(LambdaClient lambdaClient, EcrClient ecrClient,
                                                   AwsProperties properties) {
            return new LambdaReleaseClient(lambdaClient, new LambdaSmokeTest(lambdaClient, properties),
                    new EcrChampionTagger(ecrClient), properties);
        }

        private static ClientOverrideConfiguration overrides(AwsProperties properties) {
            return ClientOverrideConfiguration.builder().apiCallTimeout(properties.apiCallTimeout()).build();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "detector.aws", name = "enabled", havingValue = "false", matchIfMissing = true)
    static class Disabled {

        @Bean
        AwsDisabledAdapter awsDisabledAdapter() {
            return new AwsDisabledAdapter();
        }
    }
}
