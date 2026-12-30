package detector.admin.aws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.application.port.ArtifactStorePort;
import detector.admin.application.port.BatchJobPort;
import detector.admin.application.port.BatchJobRequest;
import detector.admin.application.port.ChampionAliasPort;
import detector.admin.application.port.InferenceReleasePort;
import detector.admin.application.port.InstanceControlPort;
import detector.admin.application.port.JobQueue;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.services.sqs.SqsClient;

class AwsConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(AwsConfiguration.class)
            .withPropertyValues("detector.aws.region=eu-north-1", "detector.aws.artifacts-bucket=b",
                    "detector.aws.inference-function=f", "detector.aws.inference-alias=champion",
                    "detector.aws.spot-queue=s", "detector.aws.ondemand-queue=o",
                    "detector.aws.api-call-timeout=5s", "detector.aws.invoke-timeout=10s");

    @Test
    void enabledUsesAwsAdapters() {
        runner.withPropertyValues("detector.aws.enabled=true").run(context -> {
            assertThat(context).getBean(BatchJobPort.class).isInstanceOf(AwsBatchJobAdapter.class);
            assertThat(context).getBean(ArtifactStorePort.class).isInstanceOf(S3ArtifactStoreAdapter.class);
            assertThat(context).getBean(ChampionAliasPort.class).isInstanceOf(LambdaChampionAliasAdapter.class);
            assertThat(context).getBean(InferenceReleasePort.class).isInstanceOf(LambdaReleaseClient.class);
            assertThat(context).getBean(InstanceControlPort.class).isInstanceOf(Ec2InstanceControlAdapter.class);
            assertThat(context).hasSingleBean(SqsClient.class);
            assertThat(context).doesNotHaveBean(AwsDisabledAdapter.class);
        });
    }

    @Test
    void disabledByDefaultUsesDisabledAdapter() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(AwsDisabledAdapter.class);
            assertThat(context).getBean(BatchJobPort.class).isInstanceOf(AwsDisabledAdapter.class);
            assertThat(context).getBean(ArtifactStorePort.class).isInstanceOf(AwsDisabledAdapter.class);
            assertThat(context).getBean(ChampionAliasPort.class).isInstanceOf(AwsDisabledAdapter.class);
            assertThat(context).getBean(InferenceReleasePort.class).isInstanceOf(AwsDisabledAdapter.class);
            assertThat(context).getBean(InstanceControlPort.class).isInstanceOf(AwsDisabledAdapter.class);
        });
    }

    @Test
    void disabledAdapterRejectsEveryOperation() {
        AwsDisabledAdapter adapter = new AwsDisabledAdapter();

        assertThatThrownBy(() -> adapter.submit(new BatchJobRequest("j", JobQueue.SPOT, "d", Map.of())))
                .isInstanceOf(AwsDisabledException.class);
        assertThatThrownBy(() -> adapter.terminate("j", "r")).isInstanceOf(AwsDisabledException.class);
        assertThatThrownBy(() -> adapter.write("runs/x", new byte[0], "text/plain"))
                .isInstanceOf(AwsDisabledException.class);
        assertThatThrownBy(() -> adapter.read("runs/x")).isInstanceOf(AwsDisabledException.class);
        assertThatThrownBy(() -> adapter.promote(new InferenceReleasePort.PromoteRequest("s3://b/models/v2/", null)))
                .isInstanceOf(AwsDisabledException.class);
        assertThatThrownBy(() -> adapter.rollback("6")).isInstanceOf(AwsDisabledException.class);
        assertThatThrownBy(() -> adapter.releaseCode("abc1234")).isInstanceOf(AwsDisabledException.class);
        assertThatThrownBy(adapter::releaseConfig).isInstanceOf(AwsDisabledException.class);
        assertThatThrownBy(adapter::stopSelf).isInstanceOf(AwsDisabledException.class);
        assertThatThrownBy(adapter::readChampion)
                .isInstanceOf(AwsDisabledException.class)
                .hasMessageContaining("detector.aws.enabled=false");
    }
}
