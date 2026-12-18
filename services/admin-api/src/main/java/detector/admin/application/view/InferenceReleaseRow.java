package detector.admin.application.view;

import java.time.Instant;
import java.util.Objects;

/**
 * Wydanie usługi oceny w historii panelu (#57).
 *
 * @param imageTag    tag obrazu dla {@link ReleaseKind#CODE}, inaczej {@code null}
 * @param fromVersion wersja aliasu {@code champion} przed wydaniem; {@code null}, gdy wydanie się nie udało
 * @param toVersion   nowa wersja aliasu; {@code null}, gdy wydanie trwa albo się nie udało
 * @param error       przyczyna niepowodzenia albo {@code null}
 * @param actor       login administratora albo „system”
 * @param finishedAt  {@code null}, gdy wydanie trwa
 */
public record InferenceReleaseRow(long id, ReleaseKind kind, String imageTag, ReleaseStatus status,
                                  String fromVersion, String toVersion, String error, String actor,
                                  Instant startedAt, Instant finishedAt) {

    public InferenceReleaseRow {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(startedAt, "startedAt");
    }
}
