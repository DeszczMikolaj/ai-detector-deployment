package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Zdarzenie z kolejki job-events (ADR-0013). Zapis: INSERT … ON CONFLICT DO NOTHING (R07). */
@Entity
@Table(schema = "ml", name = "job_event")
public class JobEvent {

    @Id
    @Column(name = "event_id")
    private String eventId;

    @Convert(converter = EventSource.Converter.class)
    @Column(name = "source")
    private EventSource source;

    @Column(name = "run_id")
    private Long runId;

    @Column(name = "aws_job_id")
    private String awsJobId;

    @Column(name = "type")
    private String type;

    @Column(name = "emitted_at")
    private Instant emittedAt;

    @Column(name = "received_at")
    private Instant receivedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload")
    private String payload;

    @Column(name = "applied")
    private Boolean applied;

    /** Dla JPA. */
    protected JobEvent() {
    }

    public JobEvent(String eventId, EventSource source, String type, String payload) {
        this.eventId = eventId;
        this.source = source;
        this.type = type;
        this.payload = payload;
        this.receivedAt = Instant.now();
        this.applied = Boolean.FALSE;
    }

    public String getEventId() {
        return eventId;
    }

    public EventSource getSource() {
        return source;
    }

    public Long getRunId() {
        return runId;
    }

    public String getAwsJobId() {
        return awsJobId;
    }

    public String getType() {
        return type;
    }

    public Instant getEmittedAt() {
        return emittedAt;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public String getPayload() {
        return payload;
    }

    public Boolean getApplied() {
        return applied;
    }
}
