package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;

/** Etap uruchomienia z postępem. */
@Entity
@Table(schema = "ml", name = "pipeline_step")
public class PipelineStep {

    @EmbeddedId
    private PipelineStepId id;

    @Enumerated(EnumType.STRING)
    @Column(name = "state")
    private StepState state;

    @Column(name = "attempt")
    private Short attempt;

    @Column(name = "progress_done")
    private Integer progressDone;

    @Column(name = "progress_total")
    private Integer progressTotal;

    @Column(name = "params_s3_uri")
    private String paramsS3Uri;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    /** Dla JPA. */
    protected PipelineStep() {
    }

    public PipelineStep(PipelineStepId id) {
        this.id = id;
        this.state = StepState.PENDING;
        this.attempt = (short) 1;
    }

    public PipelineStepId getId() {
        return id;
    }

    public StepState getState() {
        return state;
    }

    public Short getAttempt() {
        return attempt;
    }

    public Integer getProgressDone() {
        return progressDone;
    }

    public Integer getProgressTotal() {
        return progressTotal;
    }

    public String getParamsS3Uri() {
        return paramsS3Uri;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}
