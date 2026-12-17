package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Job AWS Batch uruchomienia (rodzic array joba albo jego porcja). */
@Entity
@Table(schema = "ml", name = "pipeline_job")
public class PipelineJob {

    @Id
    @Column(name = "aws_job_id")
    private String awsJobId;

    @Column(name = "run_id")
    private Long runId;

    @Enumerated(EnumType.STRING)
    @Column(name = "step_code")
    private StepCode stepCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind")
    private StepCode kind;

    @Convert(converter = QueueKind.Converter.class)
    @Column(name = "queue")
    private QueueKind queue;

    @Enumerated(EnumType.STRING)
    @Column(name = "state")
    private BatchState state;

    @Column(name = "attempt")
    private Short attempt;

    @Column(name = "array_size")
    private Integer arraySize;

    @Column(name = "parent_job_id")
    private String parentJobId;

    @Column(name = "chunk_index")
    private Integer chunkIndex;

    @Column(name = "status_reason")
    private String statusReason;

    @Column(name = "log_stream")
    private String logStream;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "stopped_at")
    private Instant stoppedAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /** Dla JPA. */
    protected PipelineJob() {
    }

    public PipelineJob(String awsJobId, Long runId, StepCode stepCode, StepCode kind, QueueKind queue) {
        this.awsJobId = awsJobId;
        this.runId = runId;
        this.stepCode = stepCode;
        this.kind = kind;
        this.queue = queue;
        this.state = BatchState.SUBMITTED;
        this.attempt = (short) 1;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public String getAwsJobId() {
        return awsJobId;
    }

    public Long getRunId() {
        return runId;
    }

    public StepCode getStepCode() {
        return stepCode;
    }

    public StepCode getKind() {
        return kind;
    }

    public QueueKind getQueue() {
        return queue;
    }

    public BatchState getState() {
        return state;
    }

    public Short getAttempt() {
        return attempt;
    }

    public Integer getArraySize() {
        return arraySize;
    }

    public String getParentJobId() {
        return parentJobId;
    }

    public Integer getChunkIndex() {
        return chunkIndex;
    }

    public String getStatusReason() {
        return statusReason;
    }

    public String getLogStream() {
        return logStream;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getStoppedAt() {
        return stoppedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
