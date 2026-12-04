package detector.admin.aws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import detector.admin.application.port.ArtifactStorePort.ArtifactAlreadyExistsException;
import detector.admin.application.port.ArtifactStorePort.ArtifactNotFoundException;
import detector.admin.application.port.ExternalServiceException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

class S3ArtifactStoreAdapterTest {

    private static final byte[] CONTENT = "{}".getBytes(StandardCharsets.UTF_8);

    private final S3Client s3 = mock(S3Client.class);
    private final S3ArtifactStoreAdapter adapter = new S3ArtifactStoreAdapter(s3, AwsTestProperties.PROPERTIES);

    @Test
    void writesRunsWithoutPrecondition() {
        adapter.write("runs/42/manifest.json", CONTENT, "application/json");

        PutObjectRequest sent = capturePut();
        assertThat(sent.bucket()).isEqualTo("artifacts-bucket");
        assertThat(sent.key()).isEqualTo("runs/42/manifest.json");
        assertThat(sent.contentType()).isEqualTo("application/json");
        assertThat(sent.ifNoneMatch()).isNull();
    }

    @Test
    void writesDatasetsOnlyAsNewObjects() {
        adapter.write("datasets/train/v2/data.tsv", CONTENT, "text/tab-separated-values");

        assertThat(capturePut().ifNoneMatch()).isEqualTo("*");
    }

    @Test
    void existingDatasetObjectIsReportedAsAlreadyExists() {
        when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow((S3Exception) S3Exception.builder().statusCode(412).message("PreconditionFailed").build());

        assertThatThrownBy(() -> adapter.write("datasets/train/v2/data.tsv", CONTENT, "text/plain"))
                .isInstanceOf(ArtifactAlreadyExistsException.class);
    }

    @Test
    void otherS3ErrorsOnWriteAreWrapped() {
        when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow((S3Exception) S3Exception.builder().statusCode(403).message("AccessDenied").build());

        assertThatThrownBy(() -> adapter.write("runs/1/x.json", CONTENT, "application/json"))
                .isInstanceOf(ExternalServiceException.class)
                .isNotInstanceOf(ArtifactAlreadyExistsException.class);
    }

    @Test
    void clientErrorsOnWriteAreWrapped() {
        when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(SdkClientException.create("timeout"));

        assertThatThrownBy(() -> adapter.write("runs/1/x.json", CONTENT, "application/json"))
                .isInstanceOf(ExternalServiceException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"models/v1/model.ubj", "llm/x/w.bin", "backups/db.dump"})
    void refusesToWriteOutsideRunsAndDatasets(String key) {
        assertThatThrownBy(() -> adapter.write(key, CONTENT, "application/octet-stream"))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(s3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "/runs/1", "runs/../models/v1/model.ubj", "runs//x"})
    void refusesInvalidKeys(String key) {
        assertThatThrownBy(() -> adapter.read(key)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(s3);
    }

    @Test
    void readsObjectBytes() {
        when(s3.getObjectAsBytes(any(GetObjectRequest.class)))
                .thenReturn(ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), CONTENT));

        assertThat(adapter.read("models/v1/metadata.json")).isEqualTo(CONTENT);
    }

    @Test
    void missingObjectIsReportedAsNotFound() {
        when(s3.getObjectAsBytes(any(GetObjectRequest.class)))
                .thenThrow((NoSuchKeyException) NoSuchKeyException.builder().statusCode(404).message("x").build());

        assertThatThrownBy(() -> adapter.read("runs/1/missing.json")).isInstanceOf(ArtifactNotFoundException.class);
    }

    @Test
    void otherErrorsOnReadAreWrapped() {
        when(s3.getObjectAsBytes(any(GetObjectRequest.class))).thenThrow(SdkClientException.create("timeout"));

        assertThatThrownBy(() -> adapter.read("runs/1/x.json"))
                .isInstanceOf(ExternalServiceException.class)
                .isNotInstanceOf(ArtifactNotFoundException.class);
    }

    private PutObjectRequest capturePut() {
        ArgumentCaptor<PutObjectRequest> sent = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(sent.capture(), any(RequestBody.class));
        return sent.getValue();
    }
}
