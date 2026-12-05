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
import java.time.Instant;
import java.util.UUID;

/** Promocja, rollback albo import modelu (tab. 28); najwyżej jedna w stanie RUNNING. */
@Entity
@Table(schema = "ml", name = "model_promotion")
public class ModelPromotion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Convert(converter = PromotionKind.Converter.class)
    @Column(name = "kind")
    private PromotionKind kind;

    @Column(name = "from_model_id")
    private Long fromModelId;

    @Column(name = "to_model_id")
    private Long toModelId;

    @Column(name = "run_id")
    private Long runId;

    @Enumerated(EnumType.STRING)
    @Column(name = "step")
    private PromotionStep step;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private PromotionStatus status;

    @Column(name = "lambda_version")
    private Integer lambdaVersion;

    @Column(name = "reason")
    private String reason;

    @Column(name = "error")
    private String error;

    @Column(name = "idempotency_key")
    private UUID idempotencyKey;

    @Column(name = "actor_user_id")
    private Long actorUserId;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    /** Dla JPA. */
    protected ModelPromotion() {
    }

    public ModelPromotion(PromotionKind kind, Long fromModelId, Long toModelId, UUID idempotencyKey) {
        this.kind = kind;
        this.fromModelId = fromModelId;
        this.toModelId = toModelId;
        this.idempotencyKey = idempotencyKey;
        this.step = PromotionStep.CREATING_VERSION;
        this.status = PromotionStatus.RUNNING;
        this.startedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public PromotionKind getKind() {
        return kind;
    }

    public Long getFromModelId() {
        return fromModelId;
    }

    public Long getToModelId() {
        return toModelId;
    }

    public Long getRunId() {
        return runId;
    }

    public PromotionStep getStep() {
        return step;
    }

    public PromotionStatus getStatus() {
        return status;
    }

    public Integer getLambdaVersion() {
        return lambdaVersion;
    }

    public String getReason() {
        return reason;
    }

    public String getError() {
        return error;
    }

    public UUID getIdempotencyKey() {
        return idempotencyKey;
    }

    public Long getActorUserId() {
        return actorUserId;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}
