package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** Próbka zamrożonego wejścia uruchomienia (P4). */
@Entity
@Table(schema = "ml", name = "pipeline_run_input")
public class PipelineRunInput {

    @EmbeddedId
    private PipelineRunInputId id;

    @Column(name = "included")
    private Boolean included;

    @Enumerated(EnumType.STRING)
    @Column(name = "excluded_reason")
    private ExcludedReason excludedReason;

    /** Dla JPA. */
    protected PipelineRunInput() {
    }

    public PipelineRunInput(PipelineRunInputId id) {
        this.id = id;
        this.included = Boolean.TRUE;
    }

    public PipelineRunInputId getId() {
        return id;
    }

    public Boolean getIncluded() {
        return included;
    }

    public ExcludedReason getExcludedReason() {
        return excludedReason;
    }
}
