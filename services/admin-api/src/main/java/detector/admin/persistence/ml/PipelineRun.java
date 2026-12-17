package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** Uruchomienie douczania (rys. 20). Pole version to @Version: +1 przy każdej zmianie i blokada optymistyczna przy równoległych zdarzeniach; panel odpytuje je z 204. */
@Entity
@Table(schema = "ml", name = "pipeline_run")
public class PipelineRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private RunStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "current_step")
    private StepCode currentStep;

    @Version
    @Column(name = "version")
    private Long version;

    @Convert(converter = QueueKind.Converter.class)
    @Column(name = "queue")
    private QueueKind queue;

    @Column(name = "generator_id")
    private Short generatorId;

    @Column(name = "prompt_template_id")
    private Long promptTemplateId;

    @Column(name = "champion_model_id_at_start")
    private Long championModelIdAtStart;

    @Column(name = "retry_of_run_id")
    private Long retryOfRunId;

    @Column(name = "idempotency_key")
    private UUID idempotencyKey;

    @Column(name = "train_snapshot_id")
    private Long trainSnapshotId;

    @Column(name = "challenger_model_id")
    private Long challengerModelId;

    @Column(name = "failure_code")
    private String failureCode;

    @Column(name = "failure_message")
    private String failureMessage;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    /** Dla JPA. */
    protected PipelineRun() {
    }

    public PipelineRun(QueueKind queue, Short generatorId, Long promptTemplateId, UUID idempotencyKey) {
        this.queue = queue;
        this.generatorId = generatorId;
        this.promptTemplateId = promptTemplateId;
        this.idempotencyKey = idempotencyKey;
        this.status = RunStatus.QUEUED;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public RunStatus getStatus() {
        return status;
    }

    public StepCode getCurrentStep() {
        return currentStep;
    }

    public void setCurrentStep(StepCode currentStep) {
        this.currentStep = currentStep;
    }

    public Long getVersion() {
        return version;
    }

    public QueueKind getQueue() {
        return queue;
    }

    public Short getGeneratorId() {
        return generatorId;
    }

    public Long getPromptTemplateId() {
        return promptTemplateId;
    }

    public Long getChampionModelIdAtStart() {
        return championModelIdAtStart;
    }

    public Long getRetryOfRunId() {
        return retryOfRunId;
    }

    public UUID getIdempotencyKey() {
        return idempotencyKey;
    }

    public Long getTrainSnapshotId() {
        return trainSnapshotId;
    }

    public Long getChallengerModelId() {
        return challengerModelId;
    }

    public String getFailureCode() {
        return failureCode;
    }

    public String getFailureMessage() {
        return failureMessage;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}
