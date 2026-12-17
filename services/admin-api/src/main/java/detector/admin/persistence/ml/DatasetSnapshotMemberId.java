package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;

/** Klucz złożony: snapshot i próbka. */
@Embeddable
public record DatasetSnapshotMemberId(
        @Column(name = "snapshot_id")
        Long snapshotId,
        @Column(name = "sample_id")
        Long sampleId) implements Serializable {
}
