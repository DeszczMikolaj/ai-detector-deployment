package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** Członek snapshotu; tylko do dopisywania (P3). */
@Entity
@Table(schema = "ml", name = "dataset_snapshot_member")
@Immutable
public class DatasetSnapshotMember {

    @EmbeddedId
    private DatasetSnapshotMemberId id;

    @Convert(converter = Split.Converter.class)
    @Column(name = "split")
    private Split split;

    /** Dla JPA. */
    protected DatasetSnapshotMember() {
    }

    public DatasetSnapshotMember(DatasetSnapshotMemberId id, Split split) {
        this.id = id;
        this.split = split;
    }

    public DatasetSnapshotMemberId getId() {
        return id;
    }

    public Split getSplit() {
        return split;
    }
}
