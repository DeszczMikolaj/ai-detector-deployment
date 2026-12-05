package detector.admin.aws;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.port.InferenceReleasePort.PromoteRequest;
import detector.admin.application.port.InferenceReleasePort.ReleaseResult;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.ecr.EcrClient;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.GetAliasRequest;

/**
 * Ręczny test procedury wydania na prawdziwym AWS (dev) — <b>zmienia alias {@code champion}</b>. Nie działa w CI:
 * uruchamia się tylko z {@code RELEASE_IT_MODEL_SHA256} (64 znaki hex), a sufiks {@code IT} nie pasuje do wzorców
 * Surefire. Promuje model championa z jego {@code MODEL_SHA256}: zmiana konfiguracji daje nową wersję, więc test
 * przechodzi całą ścieżkę zapisu (konfiguracja → publikacja → test dymny → alias → tag).
 *
 * <pre>
 * set RELEASE_IT_MODEL_SHA256=&lt;sha256 checksums.json modelu&gt;
 * .\mvnw.cmd test -Dtest=LambdaReleaseClientAwsIT
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "RELEASE_IT_MODEL_SHA256", matches = "[0-9a-f]{64}")
class LambdaReleaseClientAwsIT {

    private static final AwsProperties DEV = new AwsProperties(true, "eu-north-1",
            "ai-text-detector-artifacts-366366122547-eu-north-1", "ai-text-detector-inference", "champion",
            "ai-text-detector-spot", "ai-text-detector-ondemand", Duration.ofSeconds(30), Duration.ofSeconds(150), null);

    @Test
    void promotesModelWithChecksumThroughTheWholeProcedure() {
        String modelUri = System.getenv().getOrDefault("RELEASE_IT_MODEL_URI",
                "s3://ai-text-detector-artifacts-366366122547-eu-north-1/models/v1/");
        String sha = System.getenv("RELEASE_IT_MODEL_SHA256");
        Region region = Region.of(DEV.region());

        try (LambdaClient lambda = LambdaClient.builder().region(region)
                .httpClientBuilder(UrlConnectionHttpClient.builder().socketTimeout(DEV.invokeTimeout())).build();
             EcrClient ecr = EcrClient.builder().region(region)
                     .httpClientBuilder(UrlConnectionHttpClient.builder()).build()) {
            LambdaReleaseClient client = new LambdaReleaseClient(lambda, new LambdaSmokeTest(lambda, DEV),
                    new EcrChampionTagger(ecr), DEV);

            ReleaseResult result = client.promote(new PromoteRequest(modelUri, sha));

            System.out.println("Wydanie: " + result);
            assertThat(result.version()).isNotEqualTo(result.previousVersion());
            assertThat(lambda.getAlias(GetAliasRequest.builder().functionName(DEV.inferenceFunction())
                    .name(DEV.inferenceAlias()).build()).functionVersion()).isEqualTo(result.version());
        }
    }
}
