package detector.admin.persistence.core;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Pochodzenie próbki AI: źródło, generator, szablon i ziarno (P3). */
@Entity
@Table(schema = "core", name = "sample_lineage")
public class SampleLineage {

    @Id
    @Column(name = "generated_sample_id")
    private Long generatedSampleId;

    @Column(name = "source_sample_id")
    private Long sourceSampleId;

    @Column(name = "generator_id")
    private Short generatorId;

    @Column(name = "prompt_template_id")
    private Long promptTemplateId;

    @Column(name = "seed")
    private Long seed;

    @Column(name = "attempts")
    private Short attempts;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "generation_params")
    private String generationParams;

    @Column(name = "generated_in_run_id")
    private Long generatedInRunId;

    /** Dla JPA. */
    protected SampleLineage() {
    }

    public SampleLineage(Long generatedSampleId, Long sourceSampleId, Short generatorId, Long promptTemplateId, Long seed, Short attempts) {
        this.generatedSampleId = generatedSampleId;
        this.sourceSampleId = sourceSampleId;
        this.generatorId = generatorId;
        this.promptTemplateId = promptTemplateId;
        this.seed = seed;
        this.attempts = attempts;
        this.generationParams = "{}";
    }

    public Long getGeneratedSampleId() {
        return generatedSampleId;
    }

    public Long getSourceSampleId() {
        return sourceSampleId;
    }

    public Short getGeneratorId() {
        return generatorId;
    }

    public Long getPromptTemplateId() {
        return promptTemplateId;
    }

    public Long getSeed() {
        return seed;
    }

    public Short getAttempts() {
        return attempts;
    }

    public String getGenerationParams() {
        return generationParams;
    }

    public Long getGeneratedInRunId() {
        return generatedInRunId;
    }
}
