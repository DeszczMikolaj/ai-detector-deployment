package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Podsumowanie raportu evaluation-report.v1; pełny raport w S3 (ADR-0021, pkt 7). */
@Entity
@Table(schema = "ml", name = "evaluation_report")
public class EvaluationReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "run_id")
    private Long runId;

    @Column(name = "champion_model_id")
    private Long championModelId;

    @Column(name = "challenger_model_id")
    private Long challengerModelId;

    @Column(name = "test_snapshot_id")
    private Long testSnapshotId;

    @Column(name = "promotable")
    private Boolean promotable;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "gates")
    private String gates;

    @Column(name = "report_s3_uri")
    private String reportS3Uri;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "report_sha256")
    private String reportSha256;

    @Column(name = "created_at")
    private Instant createdAt;

    /** Dla JPA. */
    protected EvaluationReport() {
    }

    public EvaluationReport(Long challengerModelId, Long testSnapshotId, Boolean promotable, String gates, String reportS3Uri, String reportSha256) {
        this.challengerModelId = challengerModelId;
        this.testSnapshotId = testSnapshotId;
        this.promotable = promotable;
        this.gates = gates;
        this.reportS3Uri = reportS3Uri;
        this.reportSha256 = reportSha256;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getRunId() {
        return runId;
    }

    public Long getChampionModelId() {
        return championModelId;
    }

    public Long getChallengerModelId() {
        return challengerModelId;
    }

    public Long getTestSnapshotId() {
        return testSnapshotId;
    }

    public Boolean getPromotable() {
        return promotable;
    }

    public String getGates() {
        return gates;
    }

    public String getReportS3Uri() {
        return reportS3Uri;
    }

    public String getReportSha256() {
        return reportSha256;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
