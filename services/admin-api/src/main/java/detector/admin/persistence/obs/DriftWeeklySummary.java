package detector.admin.persistence.obs;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Tygodniowy agregat driftu dla wersji modelu (rys. 25); ood_rate liczy baza. */
@Entity
@Table(schema = "obs", name = "drift_weekly_summary")
public class DriftWeeklySummary {

    @EmbeddedId
    private DriftWeeklySummaryId id;

    @Column(name = "request_count")
    private Long requestCount;

    @Column(name = "ood_count")
    private Long oodCount;

    @Column(name = "ood_rate", insertable = false, updatable = false)
    private Double oodRate;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "prediction_histogram")
    private int[] predictionHistogram;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "top_ood_features")
    private String topOodFeatures;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "feature_psi")
    private String featurePsi;

    @Column(name = "computed_at")
    private Instant computedAt;

    /** Dla JPA. */
    protected DriftWeeklySummary() {
    }

    public DriftWeeklySummary(DriftWeeklySummaryId id, Long requestCount, Long oodCount, int[] predictionHistogram) {
        this.id = id;
        this.requestCount = requestCount;
        this.oodCount = oodCount;
        this.predictionHistogram = predictionHistogram;
        this.topOodFeatures = "[]";
        this.featurePsi = "{}";
        this.computedAt = Instant.now();
    }

    public DriftWeeklySummaryId getId() {
        return id;
    }

    public Long getRequestCount() {
        return requestCount;
    }

    public Long getOodCount() {
        return oodCount;
    }

    public Double getOodRate() {
        return oodRate;
    }

    public int[] getPredictionHistogram() {
        return predictionHistogram;
    }

    public String getTopOodFeatures() {
        return topOodFeatures;
    }

    public String getFeaturePsi() {
        return featurePsi;
    }

    public Instant getComputedAt() {
        return computedAt;
    }
}
