package detector.admin.persistence.core;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/** Wynik kontroli próbki: wstępny z admin-api albo wiążący z etapu VALIDATE (U-05). */
@Entity
@Table(schema = "core", name = "sample_check")
public class SampleCheck {

    @EmbeddedId
    private SampleCheckId id;

    @Convert(converter = CheckStatus.Converter.class)
    @Column(name = "status")
    private CheckStatus status;

    @Convert(converter = CheckSource.Converter.class)
    @Column(name = "source")
    private CheckSource source;

    @Column(name = "detail")
    private String detail;

    @Column(name = "checked_at")
    private Instant checkedAt;

    @Column(name = "checked_by")
    private Long checkedBy;

    @Column(name = "run_id")
    private Long runId;

    /** Dla JPA. */
    protected SampleCheck() {
    }

    public SampleCheck(SampleCheckId id, CheckStatus status, CheckSource source) {
        this.id = id;
        this.status = status;
        this.source = source;
        this.checkedAt = Instant.now();
    }

    public SampleCheck(SampleCheckId id, CheckStatus status, CheckSource source, String detail, Long checkedBy) {
        this(id, status, source);
        this.detail = detail;
        this.checkedBy = checkedBy;
    }

    /** Nowy wynik kontroli, np. decyzja administratora w {@code MANUAL_REVIEW}. */
    public void record(CheckStatus status, CheckSource source, String detail, Long checkedBy, Instant at) {
        this.status = status;
        this.source = source;
        this.detail = detail;
        this.checkedBy = checkedBy;
        this.checkedAt = at;
    }

    public SampleCheckId getId() {
        return id;
    }

    public CheckStatus getStatus() {
        return status;
    }

    public CheckSource getSource() {
        return source;
    }

    public String getDetail() {
        return detail;
    }

    public Instant getCheckedAt() {
        return checkedAt;
    }

    public Long getCheckedBy() {
        return checkedBy;
    }

    public Long getRunId() {
        return runId;
    }
}
