package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Metryka ocenianego modelu w wycinku; slice_value = null dla ALL. */
@Entity
@Table(schema = "ml", name = "evaluation_metric")
public class EvaluationMetric {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "report_id")
    private Long reportId;

    @Column(name = "model_id")
    private Long modelId;

    @Column(name = "metric_name")
    private String metricName;

    @Enumerated(EnumType.STRING)
    @Column(name = "slice_type")
    private SliceType sliceType;

    @Column(name = "slice_value")
    private String sliceValue;

    @Column(name = "n")
    private Integer n;

    @Column(name = "value")
    private Double value;

    @Column(name = "ci_low")
    private Double ciLow;

    @Column(name = "ci_high")
    private Double ciHigh;

    /** Dla JPA. */
    protected EvaluationMetric() {
    }

    public EvaluationMetric(Long reportId, Long modelId, String metricName, SliceType sliceType, String sliceValue, Integer n, Double value) {
        this.reportId = reportId;
        this.modelId = modelId;
        this.metricName = metricName;
        this.sliceType = sliceType;
        this.sliceValue = sliceValue;
        this.n = n;
        this.value = value;
    }

    public Long getId() {
        return id;
    }

    public Long getReportId() {
        return reportId;
    }

    public Long getModelId() {
        return modelId;
    }

    public String getMetricName() {
        return metricName;
    }

    public SliceType getSliceType() {
        return sliceType;
    }

    public String getSliceValue() {
        return sliceValue;
    }

    public Integer getN() {
        return n;
    }

    public Double getValue() {
        return value;
    }

    public Double getCiLow() {
        return ciLow;
    }

    public Double getCiHigh() {
        return ciHigh;
    }
}
