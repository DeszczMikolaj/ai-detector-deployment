package detector.admin.aws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import detector.admin.application.port.ExternalServiceException;
import detector.admin.application.port.InferenceReleasePort.PromoteRequest;
import detector.admin.application.port.InferenceReleasePort.ReleaseConflictException;
import detector.admin.application.port.InferenceReleasePort.ReleaseResult;
import detector.admin.application.port.InferenceReleasePort.SmokeTestFailedException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.EnvironmentResponse;
import software.amazon.awssdk.services.lambda.model.FunctionCodeLocation;
import software.amazon.awssdk.services.lambda.model.FunctionConfiguration;
import software.amazon.awssdk.services.lambda.model.GetAliasRequest;
import software.amazon.awssdk.services.lambda.model.GetAliasResponse;
import software.amazon.awssdk.services.lambda.model.GetFunctionConfigurationRequest;
import software.amazon.awssdk.services.lambda.model.GetFunctionConfigurationResponse;
import software.amazon.awssdk.services.lambda.model.GetFunctionRequest;
import software.amazon.awssdk.services.lambda.model.GetFunctionResponse;
import software.amazon.awssdk.services.lambda.model.LastUpdateStatus;
import software.amazon.awssdk.services.lambda.model.PreconditionFailedException;
import software.amazon.awssdk.services.lambda.model.PublishVersionRequest;
import software.amazon.awssdk.services.lambda.model.PublishVersionResponse;
import software.amazon.awssdk.services.lambda.model.ResourceNotFoundException;
import software.amazon.awssdk.services.lambda.model.State;
import software.amazon.awssdk.services.lambda.model.UpdateAliasRequest;
import software.amazon.awssdk.services.lambda.model.UpdateFunctionCodeRequest;
import software.amazon.awssdk.services.lambda.model.UpdateFunctionConfigurationRequest;

class LambdaReleaseClientTest {

    private static final String IMAGE = "repo:abc1234";
    private static final String RESOLVED = "366366122547.dkr.ecr.eu-north-1.amazonaws.com/ai/inference@sha256:d1";
    private static final Map<String, String> CHAMPION_ENV = Map.of("MAX_TEXT_CHARS", "20000",
            "MODEL_URI", "s3://b/models/v1/", "MODEL_SHA256", "old-sha", "SHAP_METHOD", "exact");

    private final LambdaClient lambda = mock(LambdaClient.class);
    private final LambdaSmokeTest smokeTest = mock(LambdaSmokeTest.class);
    private final EcrChampionTagger tagger = mock(EcrChampionTagger.class);
    private final Sleeper sleeper = mock(Sleeper.class);
    private final LambdaReleaseClient client = new LambdaReleaseClient(lambda, smokeTest, tagger,
            AwsTestProperties.PROPERTIES, sleeper, Clock.fixed(Instant.parse("2026-12-05T00:00:00Z"), ZoneOffset.UTC),
            3, Duration.ofMillis(1));

    @BeforeEach
    void championIsVersion8() {
        when(lambda.getAlias(any(GetAliasRequest.class)))
                .thenReturn(GetAliasResponse.builder().functionVersion("8").revisionId("alias-rev").build());
        when(lambda.getFunction(argThat((GetFunctionRequest r) -> r != null && "8".equals(r.qualifier()))))
                .thenReturn(function(CHAMPION_ENV, IMAGE, State.ACTIVE, "rev-8"));
        when(lambda.getFunction(argThat((GetFunctionRequest r) -> r != null && r.qualifier() == null)))
                .thenReturn(function(CHAMPION_ENV, IMAGE, State.ACTIVE, "rev-1"));
        when(lambda.getFunctionConfiguration(argThat((GetFunctionConfigurationRequest r) -> r != null && r.qualifier() == null)))
                .thenReturn(updated(LastUpdateStatus.SUCCESSFUL));
        when(lambda.getFunctionConfiguration(argThat((GetFunctionConfigurationRequest r) -> r != null && "9".equals(r.qualifier()))))
                .thenReturn(GetFunctionConfigurationResponse.builder().state(State.ACTIVE).build());
        when(lambda.publishVersion(any(PublishVersionRequest.class)))
                .thenReturn(PublishVersionResponse.builder().version("9").build());
    }

    @Test
    void promotePublishesChampionImageWithChallengerModelAndSwitchesAlias() {
        ReleaseResult result = client.promote(new PromoteRequest("s3://b/models/v2/", "new-sha"));

        assertThat(result.version()).isEqualTo("9");
        assertThat(result.previousVersion()).isEqualTo("8");
        assertThat(result.imageUri()).isEqualTo(IMAGE);
        assertThat(result.modelUri()).isEqualTo("s3://b/models/v2/");
        verify(lambda, never()).updateFunctionCode(any(UpdateFunctionCodeRequest.class));

        UpdateFunctionConfigurationRequest config = captureConfigUpdate();
        assertThat(config.revisionId()).isEqualTo("rev-1");
        assertThat(config.environment().variables())
                .containsEntry("MODEL_URI", "s3://b/models/v2/")
                .containsEntry("MODEL_SHA256", "new-sha")
                .containsEntry("MAX_TEXT_CHARS", "20000")
                .containsEntry("SHAP_METHOD", "exact");

        ArgumentCaptor<PublishVersionRequest> publish = ArgumentCaptor.forClass(PublishVersionRequest.class);
        verify(lambda).publishVersion(publish.capture());
        assertThat(publish.getValue().codeSha256()).isEqualTo("code-sha");
        assertThat(publish.getValue().revisionId()).isEqualTo("rev-2");

        verify(smokeTest).run("9", "v2");
        UpdateAliasRequest aliasUpdate = captureAliasUpdate();
        assertThat(aliasUpdate.functionVersion()).isEqualTo("9");
        assertThat(aliasUpdate.revisionId()).isEqualTo("alias-rev");
        verify(tagger).tag(RESOLVED, "9");
    }

    @Test
    void restoresChampionImageWhenLatestHasAnotherImage() {
        when(lambda.getFunction(argThat((GetFunctionRequest r) -> r != null && r.qualifier() == null)))
                .thenReturn(function(CHAMPION_ENV, "repo:unreleased", State.ACTIVE, "rev-1"));

        client.promote(new PromoteRequest("s3://b/models/v2/", "new-sha"));

        ArgumentCaptor<UpdateFunctionCodeRequest> code = ArgumentCaptor.forClass(UpdateFunctionCodeRequest.class);
        verify(lambda).updateFunctionCode(code.capture());
        assertThat(code.getValue().imageUri()).isEqualTo(IMAGE);
        assertThat(code.getValue().revisionId()).isEqualTo("rev-1");
        assertThat(captureConfigUpdate().revisionId()).isEqualTo("rev-2");
    }

    @Test
    void challengerWithoutChecksumDropsChampionChecksum() {
        client.promote(new PromoteRequest("s3://b/models/v2/", null));

        assertThat(captureConfigUpdate().environment().variables()).doesNotContainKey("MODEL_SHA256");
    }

    @Test
    void revisionConflictAbortsBeforePublishing() {
        when(lambda.updateFunctionConfiguration(any(UpdateFunctionConfigurationRequest.class)))
                .thenThrow(PreconditionFailedException.builder().message("revision changed").build());

        assertThatThrownBy(() -> client.promote(new PromoteRequest("s3://b/models/v2/", "x")))
                .isInstanceOf(ReleaseConflictException.class);
        verify(lambda, never()).publishVersion(any(PublishVersionRequest.class));
        verify(lambda, never()).updateAlias(any(UpdateAliasRequest.class));
    }

    @Test
    void aliasChangedDuringReleaseIsAConflict() {
        when(lambda.updateAlias(any(UpdateAliasRequest.class)))
                .thenThrow(PreconditionFailedException.builder().message("alias changed").build());

        assertThatThrownBy(() -> client.promote(new PromoteRequest("s3://b/models/v2/", "x")))
                .isInstanceOf(ReleaseConflictException.class)
                .hasMessageContaining("alias bez zmian");
        verify(tagger, never()).tag(anyString(), anyString());
    }

    @Test
    void failedSmokeTestLeavesAliasUnchanged() {
        doThrow(new SmokeTestFailedException("model_version=v1")).when(smokeTest).run("9", "v2");

        assertThatThrownBy(() -> client.promote(new PromoteRequest("s3://b/models/v2/", "x")))
                .isInstanceOf(SmokeTestFailedException.class);
        verify(lambda, never()).updateAlias(any(UpdateAliasRequest.class));
    }

    @Test
    void waitsForUpdateAndActivation() {
        when(lambda.getFunctionConfiguration(argThat((GetFunctionConfigurationRequest r) -> r != null && r.qualifier() == null)))
                .thenReturn(updated(LastUpdateStatus.IN_PROGRESS), updated(LastUpdateStatus.SUCCESSFUL));
        when(lambda.getFunctionConfiguration(argThat((GetFunctionConfigurationRequest r) -> r != null && "9".equals(r.qualifier()))))
                .thenReturn(GetFunctionConfigurationResponse.builder().state(State.PENDING).build(),
                        GetFunctionConfigurationResponse.builder().state(State.ACTIVE).build());

        assertThat(client.promote(new PromoteRequest("s3://b/models/v2/", "x")).version()).isEqualTo("9");
        verify(sleeper, times(2)).sleep(Duration.ofMillis(1));
    }

    @Test
    void failedUpdateAbortsRelease() {
        when(lambda.getFunctionConfiguration(argThat((GetFunctionConfigurationRequest r) -> r != null && r.qualifier() == null)))
                .thenReturn(updated(LastUpdateStatus.FAILED));

        assertThatThrownBy(() -> client.promote(new PromoteRequest("s3://b/models/v2/", "x")))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("nieudana");
        verify(lambda, never()).publishVersion(any(PublishVersionRequest.class));
    }

    @Test
    void updateThatNeverFinishesTimesOut() {
        when(lambda.getFunctionConfiguration(argThat((GetFunctionConfigurationRequest r) -> r != null && r.qualifier() == null)))
                .thenReturn(updated(LastUpdateStatus.IN_PROGRESS));

        assertThatThrownBy(() -> client.promote(new PromoteRequest("s3://b/models/v2/", "x")))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("oczekiwanym czasie");
    }

    @Test
    void failedVersionAbortsRelease() {
        when(lambda.getFunctionConfiguration(argThat((GetFunctionConfigurationRequest r) -> r != null && "9".equals(r.qualifier()))))
                .thenReturn(GetFunctionConfigurationResponse.builder().state(State.FAILED).stateReason("init").build());

        assertThatThrownBy(() -> client.promote(new PromoteRequest("s3://b/models/v2/", "x")))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("Failed");
    }

    @Test
    void tagFailureDoesNotUndoTheRelease() {
        when(tagger.tag(anyString(), anyString())).thenThrow(new ExternalServiceException("ECR"));

        assertThat(client.promote(new PromoteRequest("s3://b/models/v2/", "x")).version()).isEqualTo("9");
    }

    @Test
    void awsErrorsAreWrapped() {
        when(lambda.getAlias(any(GetAliasRequest.class))).thenThrow(SdkClientException.create("no credentials"));

        assertThatThrownBy(() -> client.promote(new PromoteRequest("s3://b/models/v2/", "x")))
                .isInstanceOf(ExternalServiceException.class)
                .isNotInstanceOf(ReleaseConflictException.class);
    }

    @Test
    void rollbackSwitchesAliasAfterSmokeTest() {
        when(lambda.getFunction(argThat((GetFunctionRequest r) -> r != null && "6".equals(r.qualifier()))))
                .thenReturn(function(Map.of("MODEL_URI", "s3://b/models/v1/"), "repo:e044a90", State.INACTIVE, "rev-6"));

        ReleaseResult result = client.rollback("6");

        assertThat(result.version()).isEqualTo("6");
        assertThat(result.previousVersion()).isEqualTo("8");
        assertThat(result.imageUri()).isEqualTo("repo:e044a90");
        verify(smokeTest).run("6", "v1");
        assertThat(captureAliasUpdate().functionVersion()).isEqualTo("6");
        verify(tagger).tag(RESOLVED, "6");
        verify(lambda, never()).publishVersion(any(PublishVersionRequest.class));
    }

    @Test
    void rollbackToCurrentVersionKeepsAlias() {
        client.rollback("8");

        verify(smokeTest).run("8", "v1");
        verify(lambda, never()).updateAlias(any(UpdateAliasRequest.class));
    }

    @Test
    void rollbackWithFailedSmokeTestLeavesAliasUnchanged() {
        when(lambda.getFunction(argThat((GetFunctionRequest r) -> r != null && "6".equals(r.qualifier()))))
                .thenReturn(function(Map.of("MODEL_URI", "s3://b/models/v1/"), "repo:e044a90", State.ACTIVE, "rev-6"));
        doThrow(new SmokeTestFailedException("timeout")).when(smokeTest).run(eq("6"), anyString());

        assertThatThrownBy(() -> client.rollback("6")).isInstanceOf(SmokeTestFailedException.class);
        verify(lambda, never()).updateAlias(any(UpdateAliasRequest.class));
    }

    @Test
    void rollbackRejectsMissingAndInvalidVersions() {
        when(lambda.getFunction(argThat((GetFunctionRequest r) -> r != null && "99".equals(r.qualifier()))))
                .thenThrow(ResourceNotFoundException.builder().message("not found").build());
        when(lambda.getFunction(argThat((GetFunctionRequest r) -> r != null && "5".equals(r.qualifier()))))
                .thenReturn(function(Map.of(), IMAGE, State.FAILED, "rev-5"));
        when(lambda.getFunction(argThat((GetFunctionRequest r) -> r != null && "4".equals(r.qualifier()))))
                .thenThrow(SdkClientException.create("timeout"));

        assertThatThrownBy(() -> client.rollback("99")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.rollback("$LATEST")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.rollback("5")).isInstanceOf(ExternalServiceException.class);
        assertThatThrownBy(() -> client.rollback("4")).isInstanceOf(ExternalServiceException.class);
        verify(smokeTest, never()).run(anyString(), any());
    }

    @Test
    void releaseOfNewImageKeepsChampionModel() {
        when(lambda.getFunction(argThat((GetFunctionRequest r) -> r != null && "9".equals(r.qualifier()))))
                .thenReturn(function(CHAMPION_ENV, "repo:new", State.ACTIVE, "rev-9"));

        ReleaseResult result = client.release("repo:new", null, null, "code repo:new");

        assertThat(result.modelUri()).isEqualTo("s3://b/models/v1/");
        assertThat(captureConfigUpdate().environment().variables()).containsEntry("MODEL_SHA256", "old-sha");
        verify(lambda).updateFunctionCode(any(UpdateFunctionCodeRequest.class));
        verify(tagger).tag(RESOLVED, "9");
    }

    @Test
    void releaseCodeChecksTheImageAndKeepsChampionModel() {
        when(lambda.getFunction(argThat((GetFunctionRequest r) -> r != null && "9".equals(r.qualifier()))))
                .thenReturn(function(CHAMPION_ENV, "repo:def5678", State.ACTIVE, "rev-9"));

        ReleaseResult result = client.releaseCode("def5678");

        verify(tagger).requireImage("repo:def5678");
        ArgumentCaptor<UpdateFunctionCodeRequest> code = ArgumentCaptor.forClass(UpdateFunctionCodeRequest.class);
        verify(lambda).updateFunctionCode(code.capture());
        assertThat(code.getValue().imageUri()).isEqualTo("repo:def5678");
        assertThat(result.imageUri()).isEqualTo("repo:def5678");
        assertThat(result.modelUri()).isEqualTo("s3://b/models/v1/");
        assertThat(captureConfigUpdate().environment().variables()).containsEntry("MODEL_SHA256", "old-sha");
        verify(smokeTest).run("9", "v1");
        assertThat(captureAliasUpdate().functionVersion()).isEqualTo("9");
    }

    @Test
    void releaseCodeRejectsInvalidTagsAndMissingImagesBeforeChangingAnything() {
        assertThatThrownBy(() -> client.releaseCode("ABC1234")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.releaseCode(null)).isInstanceOf(IllegalArgumentException.class);
        doThrow(new IllegalArgumentException("Obrazu repo:def5678 nie ma w ECR")).when(tagger)
                .requireImage("repo:def5678");

        assertThatThrownBy(() -> client.releaseCode("def5678")).hasMessageContaining("nie ma w ECR");
        verify(lambda, never()).updateFunctionCode(any(UpdateFunctionCodeRequest.class));
        verify(lambda, never()).publishVersion(any(PublishVersionRequest.class));
    }

    @Test
    void releaseCodeWrapsEcrErrors() {
        doThrow(SdkClientException.create("ecr down")).when(tagger).requireImage(anyString());

        assertThatThrownBy(() -> client.releaseCode("def5678")).isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("ecr down");
    }

    @Test
    void releaseConfigPublishesChampionImageAndModelWithLatestConfiguration() {
        ReleaseResult result = client.releaseConfig();

        assertThat(result.imageUri()).isEqualTo(IMAGE);
        assertThat(result.modelUri()).isEqualTo("s3://b/models/v1/");
        verify(lambda, never()).updateFunctionCode(any(UpdateFunctionCodeRequest.class));
        assertThat(captureConfigUpdate().environment().variables())
                .containsEntry("MODEL_URI", "s3://b/models/v1/")
                .containsEntry("MODEL_SHA256", "old-sha")
                .containsEntry("MAX_TEXT_CHARS", "20000");
        verify(smokeTest).run("9", "v1");
        assertThat(captureAliasUpdate().functionVersion()).isEqualTo("9");
    }

    @Test
    void repositoryDropsTagAndDigestButKeepsRegistryPort() {
        assertThat(LambdaReleaseClient.repository("1.dkr.ecr.eu-north-1.amazonaws.com/ai/inference:abc1234"))
                .isEqualTo("1.dkr.ecr.eu-north-1.amazonaws.com/ai/inference");
        assertThat(LambdaReleaseClient.repository("1.dkr.ecr.eu-north-1.amazonaws.com/ai/inference@sha256:d1"))
                .isEqualTo("1.dkr.ecr.eu-north-1.amazonaws.com/ai/inference");
        assertThat(LambdaReleaseClient.repository("localhost:5000/inference")).isEqualTo("localhost:5000/inference");
    }

    @Test
    void modelVersionIsTheLastPrefixSegment() {
        assertThat(LambdaReleaseClient.modelVersion("s3://b/models/v2/")).isEqualTo("v2");
        assertThat(LambdaReleaseClient.modelVersion("s3://b/models/v3")).isEqualTo("v3");
        assertThat(LambdaReleaseClient.modelVersion(null)).isNull();
    }

    @Test
    void promoteRequestRequiresAModelPrefix() {
        assertThatThrownBy(() -> new PromoteRequest("models/v2", null)).isInstanceOf(IllegalArgumentException.class);
    }

    private UpdateFunctionConfigurationRequest captureConfigUpdate() {
        ArgumentCaptor<UpdateFunctionConfigurationRequest> config =
                ArgumentCaptor.forClass(UpdateFunctionConfigurationRequest.class);
        verify(lambda).updateFunctionConfiguration(config.capture());
        return config.getValue();
    }

    private UpdateAliasRequest captureAliasUpdate() {
        ArgumentCaptor<UpdateAliasRequest> alias = ArgumentCaptor.forClass(UpdateAliasRequest.class);
        verify(lambda).updateAlias(alias.capture());
        return alias.getValue();
    }

    private static GetFunctionConfigurationResponse updated(LastUpdateStatus status) {
        return GetFunctionConfigurationResponse.builder().lastUpdateStatus(status).lastUpdateStatusReason("reason")
                .revisionId("rev-2").codeSha256("code-sha").build();
    }

    private static GetFunctionResponse function(Map<String, String> env, String image, State state, String revision) {
        return GetFunctionResponse.builder()
                .configuration(FunctionConfiguration.builder()
                        .environment(EnvironmentResponse.builder().variables(new HashMap<>(env)).build())
                        .state(state)
                        .revisionId(revision)
                        .build())
                .code(FunctionCodeLocation.builder().imageUri(image).resolvedImageUri(RESOLVED).build())
                .build();
    }
}
