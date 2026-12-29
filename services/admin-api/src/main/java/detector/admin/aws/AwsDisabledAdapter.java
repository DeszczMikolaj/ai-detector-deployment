package detector.admin.aws;

import detector.admin.application.port.ArtifactStorePort;
import detector.admin.application.port.BatchJobPort;
import detector.admin.application.port.BatchJobRequest;
import detector.admin.application.port.ChampionAliasPort;
import detector.admin.application.port.ChampionPair;
import detector.admin.application.port.InferenceReleasePort;
import detector.admin.application.port.InstanceControlPort;

/**
 * Adapter wszystkich portów AWS przy {@code detector.aws.enabled=false}: aplikacja startuje bez poświadczeń,
 * a każda operacja wymagająca AWS kończy się czytelnym {@link AwsDisabledException}.
 */
public class AwsDisabledAdapter implements BatchJobPort, ArtifactStorePort, ChampionAliasPort, InferenceReleasePort,
        InstanceControlPort {

    @Override
    public String submit(BatchJobRequest request) {
        throw new AwsDisabledException();
    }

    @Override
    public void terminate(String jobId, String reason) {
        throw new AwsDisabledException();
    }

    @Override
    public void write(String key, byte[] content, String contentType) {
        throw new AwsDisabledException();
    }

    @Override
    public byte[] read(String key) {
        throw new AwsDisabledException();
    }

    @Override
    public ChampionPair readChampion() {
        throw new AwsDisabledException();
    }

    @Override
    public ReleaseResult promote(PromoteRequest request) {
        throw new AwsDisabledException();
    }

    @Override
    public ReleaseResult rollback(String targetVersion) {
        throw new AwsDisabledException();
    }

    @Override
    public ReleaseResult releaseCode(String imageTag) {
        throw new AwsDisabledException();
    }

    @Override
    public ReleaseResult releaseConfig() {
        throw new AwsDisabledException();
    }

    @Override
    public void stopSelf() {
        throw new AwsDisabledException();
    }
}
