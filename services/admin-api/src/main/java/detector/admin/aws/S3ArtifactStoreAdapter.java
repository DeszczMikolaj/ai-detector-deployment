package detector.admin.aws;

import detector.admin.application.port.ArtifactStorePort;
import detector.admin.application.port.ExternalServiceException;
import java.util.List;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * {@link ArtifactStorePort} na buckecie artefaktów. Zapis tylko do {@code runs/} i {@code datasets/} — ograniczenie
 * sprawdzane tu, zanim żądanie trafi do S3 (to samo wymusza rola IAM instancji). Zapis do {@code datasets/} z
 * {@code If-None-Match: *}: zbiory są niezmienne, a istniejący obiekt daje 412.
 */
public class S3ArtifactStoreAdapter implements ArtifactStorePort {

    static final String RUNS = "runs/";
    static final String DATASETS = "datasets/";
    private static final List<String> WRITABLE_PREFIXES = List.of(RUNS, DATASETS);
    private static final int PRECONDITION_FAILED = 412;

    private final S3Client s3;
    private final String bucket;

    public S3ArtifactStoreAdapter(S3Client s3, AwsProperties properties) {
        this.s3 = s3;
        this.bucket = properties.artifactsBucket();
    }

    @Override
    public void write(String key, byte[] content, String contentType) {
        validateKey(key);
        if (WRITABLE_PREFIXES.stream().noneMatch(key::startsWith)) {
            throw new IllegalArgumentException("admin-api zapisuje tylko do " + WRITABLE_PREFIXES + ", nie do: " + key);
        }
        PutObjectRequest.Builder request = PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType);
        if (key.startsWith(DATASETS)) {
            request.ifNoneMatch("*");
        }
        try {
            s3.putObject(request.build(), RequestBody.fromBytes(content));
        } catch (S3Exception e) {
            if (e.statusCode() == PRECONDITION_FAILED) {
                throw new ArtifactAlreadyExistsException(key);
            }
            throw new ExternalServiceException("Zapis do S3 nieudany (" + key + "): " + e.getMessage(), e);
        } catch (SdkException e) {
            throw new ExternalServiceException("Zapis do S3 nieudany (" + key + "): " + e.getMessage(), e);
        }
    }

    @Override
    public byte[] read(String key) {
        validateKey(key);
        try {
            return s3.getObjectAsBytes(GetObjectRequest.builder().bucket(bucket).key(key).build()).asByteArray();
        } catch (NoSuchKeyException e) {
            throw new ArtifactNotFoundException(key);
        } catch (SdkException e) {
            throw new ExternalServiceException("Odczyt z S3 nieudany (" + key + "): " + e.getMessage(), e);
        }
    }

    private static void validateKey(String key) {
        if (key == null || key.isBlank() || key.startsWith("/") || key.contains("..") || key.contains("//")) {
            throw new IllegalArgumentException("Niepoprawny klucz S3: " + key);
        }
    }
}
