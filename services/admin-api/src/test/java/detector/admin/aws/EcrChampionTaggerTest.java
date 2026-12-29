package detector.admin.aws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import detector.admin.application.port.ExternalServiceException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.ecr.EcrClient;
import software.amazon.awssdk.services.ecr.model.BatchGetImageRequest;
import software.amazon.awssdk.services.ecr.model.BatchGetImageResponse;
import software.amazon.awssdk.services.ecr.model.Image;
import software.amazon.awssdk.services.ecr.model.ImageTagAlreadyExistsException;
import software.amazon.awssdk.services.ecr.model.PutImageRequest;

class EcrChampionTaggerTest {

    private static final String RESOLVED =
            "366366122547.dkr.ecr.eu-north-1.amazonaws.com/ai-text-detector/inference@sha256:abc";

    private final EcrClient ecr = mock(EcrClient.class);
    private final EcrChampionTagger tagger = new EcrChampionTagger(ecr);

    @Test
    void retagsTheManifestWithoutCopyingLayers() {
        when(ecr.batchGetImage(any(BatchGetImageRequest.class))).thenReturn(BatchGetImageResponse.builder()
                .images(Image.builder().imageManifest("{}").imageManifestMediaType("application/vnd.oci.image.manifest.v1+json")
                        .build())
                .build());

        assertThat(tagger.tag(RESOLVED, "9")).isEqualTo("champion-9");

        ArgumentCaptor<PutImageRequest> put = ArgumentCaptor.forClass(PutImageRequest.class);
        verify(ecr).putImage(put.capture());
        assertThat(put.getValue().registryId()).isEqualTo("366366122547");
        assertThat(put.getValue().repositoryName()).isEqualTo("ai-text-detector/inference");
        assertThat(put.getValue().imageDigest()).isEqualTo("sha256:abc");
        assertThat(put.getValue().imageTag()).isEqualTo("champion-9");
        assertThat(put.getValue().imageManifest()).isEqualTo("{}");
    }

    @Test
    void existingTagIsAccepted() {
        when(ecr.batchGetImage(any(BatchGetImageRequest.class)))
                .thenReturn(BatchGetImageResponse.builder().images(Image.builder().imageManifest("{}").build()).build());
        when(ecr.putImage(any(PutImageRequest.class)))
                .thenThrow(ImageTagAlreadyExistsException.builder().message("exists").build());

        assertThat(tagger.tag(RESOLVED, "8")).isEqualTo("champion-8");
    }

    @Test
    void missingImageAndInvalidUriAreErrors() {
        when(ecr.batchGetImage(any(BatchGetImageRequest.class))).thenReturn(BatchGetImageResponse.builder().build());

        assertThatThrownBy(() -> tagger.tag(RESOLVED, "9")).isInstanceOf(ExternalServiceException.class);
        assertThatThrownBy(() -> tagger.tag("repo:tag", "9")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void requireImageLooksUpTheTagInItsRepository() {
        when(ecr.batchGetImage(any(BatchGetImageRequest.class))).thenReturn(BatchGetImageResponse.builder()
                .images(Image.builder().imageManifest("{}").build()).build());

        tagger.requireImage("366366122547.dkr.ecr.eu-north-1.amazonaws.com/ai-text-detector/inference:def5678");

        ArgumentCaptor<BatchGetImageRequest> request = ArgumentCaptor.forClass(BatchGetImageRequest.class);
        verify(ecr).batchGetImage(request.capture());
        assertThat(request.getValue().registryId()).isEqualTo("366366122547");
        assertThat(request.getValue().repositoryName()).isEqualTo("ai-text-detector/inference");
        assertThat(request.getValue().imageIds().getFirst().imageTag()).isEqualTo("def5678");
    }

    @Test
    void requireImageRejectsMissingImagesAndUrisWithoutTag() {
        when(ecr.batchGetImage(any(BatchGetImageRequest.class))).thenReturn(BatchGetImageResponse.builder().build());

        assertThatThrownBy(() -> tagger.requireImage(
                "366366122547.dkr.ecr.eu-north-1.amazonaws.com/ai-text-detector/inference:def5678"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("nie ma w ECR");
        assertThatThrownBy(() -> tagger.requireImage("no-repository")).isInstanceOf(IllegalArgumentException.class);
    }
}
