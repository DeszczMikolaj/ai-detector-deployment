package detector.admin.persistence.core;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Wektor cech próbki w wersji schematu (D1); długość i skończoność pilnuje baza. */
@Entity
@Table(schema = "core", name = "sample_features")
public class SampleFeatures {

    @EmbeddedId
    private SampleFeaturesId id;

    @Column(name = "feature_count")
    private Short featureCount;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "feature_values")
    private double[] featureValues;

    @Column(name = "extracted_in_run_id")
    private Long extractedInRunId;

    /** Dla JPA. */
    protected SampleFeatures() {
    }

    public SampleFeatures(SampleFeaturesId id, Short featureCount, double[] featureValues) {
        this.id = id;
        this.featureCount = featureCount;
        this.featureValues = featureValues;
    }

    public SampleFeaturesId getId() {
        return id;
    }

    public Short getFeatureCount() {
        return featureCount;
    }

    public double[] getFeatureValues() {
        return featureValues;
    }

    public Long getExtractedInRunId() {
        return extractedInRunId;
    }
}
