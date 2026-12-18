package detector.admin.aws;

import detector.admin.application.port.ExternalServiceException;
import java.util.List;
import software.amazon.awssdk.services.ecr.EcrClient;
import software.amazon.awssdk.services.ecr.model.BatchGetImageRequest;
import software.amazon.awssdk.services.ecr.model.Image;
import software.amazon.awssdk.services.ecr.model.ImageAlreadyExistsException;
import software.amazon.awssdk.services.ecr.model.ImageIdentifier;
import software.amazon.awssdk.services.ecr.model.ImageTagAlreadyExistsException;
import software.amazon.awssdk.services.ecr.model.PutImageRequest;

/**
 * Tag {@code champion-N} na obrazie wersji championa (ADR-0023, pkt 6; U-22): reguła cyklu życia ECR o najwyższym
 * priorytecie zachowuje 10 ostatnich takich obrazów. Pobiera manifest i zapisuje go z nowym tagiem — warstwy nie są
 * kopiowane. Istniejący tag (tagi w repozytorium są niezmienne) jest pomijany.
 */
class EcrChampionTagger {

    private static final List<String> MANIFEST_TYPES = List.of(
            "application/vnd.docker.distribution.manifest.v2+json",
            "application/vnd.oci.image.manifest.v1+json",
            "application/vnd.docker.distribution.manifest.list.v2+json",
            "application/vnd.oci.image.index.v1+json");

    private final EcrClient ecr;

    EcrChampionTagger(EcrClient ecr) {
        this.ecr = ecr;
    }

    /**
     * Czy obraz {@code <repozytorium>:<tag>} istnieje — przed wydaniem {@code code} (#57).
     *
     * @param imageUri {@code <konto>.dkr.ecr.<region>.amazonaws.com/<repozytorium>:<tag>}
     * @throws IllegalArgumentException obrazu nie ma w ECR
     */
    void requireImage(String imageUri) {
        int slash = imageUri.indexOf('/');
        int colon = imageUri.lastIndexOf(':');
        if (slash < 0 || colon < slash) {
            throw new IllegalArgumentException("Oczekiwano obrazu z tagiem: " + imageUri);
        }
        String repository = imageUri.substring(slash + 1, colon);
        String tag = imageUri.substring(colon + 1);
        List<Image> images = ecr.batchGetImage(BatchGetImageRequest.builder()
                .registryId(imageUri.substring(0, imageUri.indexOf('.')))
                .repositoryName(repository)
                .imageIds(ImageIdentifier.builder().imageTag(tag).build())
                .acceptedMediaTypes(MANIFEST_TYPES)
                .build()).images();
        if (images.isEmpty()) {
            throw new IllegalArgumentException("Obrazu " + repository + ":" + tag + " nie ma w ECR");
        }
    }

    /**
     * @param resolvedImageUri {@code <konto>.dkr.ecr.<region>.amazonaws.com/<repozytorium>@sha256:…}
     * @return nadany (albo już istniejący) tag
     */
    String tag(String resolvedImageUri, String version) {
        int slash = resolvedImageUri.indexOf('/');
        int at = resolvedImageUri.indexOf('@');
        if (slash < 0 || at < slash) {
            throw new IllegalArgumentException("Oczekiwano obrazu z digestem: " + resolvedImageUri);
        }
        String registryId = resolvedImageUri.substring(0, resolvedImageUri.indexOf('.'));
        String repository = resolvedImageUri.substring(slash + 1, at);
        String digest = resolvedImageUri.substring(at + 1);
        String tag = "champion-" + version;

        List<Image> images = ecr.batchGetImage(BatchGetImageRequest.builder()
                .registryId(registryId)
                .repositoryName(repository)
                .imageIds(ImageIdentifier.builder().imageDigest(digest).build())
                .acceptedMediaTypes(MANIFEST_TYPES)
                .build()).images();
        if (images.isEmpty()) {
            throw new ExternalServiceException("Obrazu " + repository + "@" + digest + " nie ma w ECR");
        }
        Image image = images.getFirst();
        try {
            ecr.putImage(PutImageRequest.builder()
                    .registryId(registryId)
                    .repositoryName(repository)
                    .imageTag(tag)
                    .imageDigest(digest)
                    .imageManifest(image.imageManifest())
                    .imageManifestMediaType(image.imageManifestMediaType())
                    .build());
        } catch (ImageAlreadyExistsException | ImageTagAlreadyExistsException e) {
            // Tag już jest — np. ponowny rollback do tej samej wersji.
        }
        return tag;
    }
}
