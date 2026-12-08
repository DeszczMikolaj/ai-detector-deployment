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

/** Model w rejestrze (rys. 21); najwyżej jeden champion (indeks częściowy). */
@Entity
@Table(schema = "ml", name = "model_registry")
public class ModelRegistry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "model_version")
    private String modelVersion;

    @Convert(converter = ModelStatus.Converter.class)
    @Column(name = "status")
    private ModelStatus status;

    @Column(name = "artifact_s3_uri")
    private String artifactS3Uri;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "model_sha256")
    private String modelSha256;

    /** SHA-256 {@code checksums.json} = {@code MODEL_SHA256} wersji Lambdy (ADR-0023, pkt 6). */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "artifact_sha256")
    private String artifactSha256;

    @Column(name = "feature_schema_id")
    private Short featureSchemaId;

    @Column(name = "train_snapshot_id")
    private Long trainSnapshotId;

    @Column(name = "pipeline_run_id")
    private Long pipelineRunId;

    @Column(name = "spacy_model")
    private String spacyModel;

    @Column(name = "spacy_version")
    private String spacyVersion;

    @Column(name = "xgboost_version")
    private String xgboostVersion;

    @Column(name = "features_package_version")
    private String featuresPackageVersion;

    @Column(name = "git_commit")
    private String gitCommit;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "hyperparameters")
    private String hyperparameters;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "train_metrics")
    private String trainMetrics;

    @Column(name = "lambda_version")
    private Integer lambdaVersion;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "rejected_at")
    private Instant rejectedAt;

    @Column(name = "rejected_reason")
    private String rejectedReason;

    /** Dla JPA. */
    protected ModelRegistry() {
    }

    public ModelRegistry(String modelVersion, ModelStatus status, String artifactS3Uri, String modelSha256, String artifactSha256, Short featureSchemaId, String spacyModel, String spacyVersion, String xgboostVersion, String featuresPackageVersion) {
        this.modelVersion = modelVersion;
        this.status = status;
        this.artifactS3Uri = artifactS3Uri;
        this.modelSha256 = modelSha256;
        this.artifactSha256 = artifactSha256;
        this.featureSchemaId = featureSchemaId;
        this.spacyModel = spacyModel;
        this.spacyVersion = spacyVersion;
        this.xgboostVersion = xgboostVersion;
        this.featuresPackageVersion = featuresPackageVersion;
        this.hyperparameters = "{}";
        this.trainMetrics = "{}";
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public ModelStatus getStatus() {
        return status;
    }

    public String getArtifactS3Uri() {
        return artifactS3Uri;
    }

    public String getModelSha256() {
        return modelSha256;
    }

    public String getArtifactSha256() {
        return artifactSha256;
    }

    public Short getFeatureSchemaId() {
        return featureSchemaId;
    }

    public Long getTrainSnapshotId() {
        return trainSnapshotId;
    }

    public Long getPipelineRunId() {
        return pipelineRunId;
    }

    public String getSpacyModel() {
        return spacyModel;
    }

    public String getSpacyVersion() {
        return spacyVersion;
    }

    public String getXgboostVersion() {
        return xgboostVersion;
    }

    public String getFeaturesPackageVersion() {
        return featuresPackageVersion;
    }

    public String getGitCommit() {
        return gitCommit;
    }

    public String getHyperparameters() {
        return hyperparameters;
    }

    public String getTrainMetrics() {
        return trainMetrics;
    }

    public Integer getLambdaVersion() {
        return lambdaVersion;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getRejectedAt() {
        return rejectedAt;
    }

    public String getRejectedReason() {
        return rejectedReason;
    }
}
