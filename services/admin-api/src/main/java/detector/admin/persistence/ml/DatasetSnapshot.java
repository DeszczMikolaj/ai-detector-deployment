package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Niezmienny snapshot zbioru treningowego albo testowego (D5, ADR-0019, ADR-0020). */
@Entity
@Table(schema = "ml", name = "dataset_snapshot")
public class DatasetSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Convert(converter = SnapshotPurpose.Converter.class)
    @Column(name = "purpose")
    private SnapshotPurpose purpose;

    @Column(name = "name")
    private String name;

    @Column(name = "feature_schema_id")
    private Short featureSchemaId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "pool_policy")
    private String poolPolicy;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "split_policy")
    private String splitPolicy;

    @Column(name = "manifest_s3_uri")
    private String manifestS3Uri;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "manifest_sha256")
    private String manifestSha256;

    @Column(name = "features_s3_uri")
    private String featuresS3Uri;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "features_sha256")
    private String featuresSha256;

    @Column(name = "sample_count")
    private Integer sampleCount;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "counts")
    private String counts;

    @Column(name = "created_in_run_id")
    private Long createdInRunId;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "frozen_at")
    private Instant frozenAt;

    @Column(name = "retired_at")
    private Instant retiredAt;

    /** Dla JPA. */
    protected DatasetSnapshot() {
    }

    public DatasetSnapshot(SnapshotPurpose purpose, String name, Short featureSchemaId, String poolPolicy, String splitPolicy, Integer sampleCount) {
        this.purpose = purpose;
        this.name = name;
        this.featureSchemaId = featureSchemaId;
        this.poolPolicy = poolPolicy;
        this.splitPolicy = splitPolicy;
        this.sampleCount = sampleCount;
        this.counts = "{}";
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public SnapshotPurpose getPurpose() {
        return purpose;
    }

    public String getName() {
        return name;
    }

    public Short getFeatureSchemaId() {
        return featureSchemaId;
    }

    public String getPoolPolicy() {
        return poolPolicy;
    }

    public String getSplitPolicy() {
        return splitPolicy;
    }

    public String getManifestS3Uri() {
        return manifestS3Uri;
    }

    public String getManifestSha256() {
        return manifestSha256;
    }

    public String getFeaturesS3Uri() {
        return featuresS3Uri;
    }

    public String getFeaturesSha256() {
        return featuresSha256;
    }

    public Integer getSampleCount() {
        return sampleCount;
    }

    public String getCounts() {
        return counts;
    }

    public Long getCreatedInRunId() {
        return createdInRunId;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getFrozenAt() {
        return frozenAt;
    }

    public Instant getRetiredAt() {
        return retiredAt;
    }
}
