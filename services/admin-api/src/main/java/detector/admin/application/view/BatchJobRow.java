package detector.admin.application.view;

import java.time.OffsetDateTime;
import java.util.Objects;

/**
 * Job AWS Batch (A8).
 *
 * @param runnableTooLong job czeka w {@code RUNNABLE} dłużej niż próg (brak pojemności Spot — podpowiedź kolejki
 *                        ondemand)
 * @param logsHref        link do logów w CloudWatch albo {@code null}
 */
public record BatchJobRow(String awsJobId, JobKind kind, String queue, BatchState state, int attempt,
                          Integer chunkIndex, Integer chunkTotal, OffsetDateTime createdAt, OffsetDateTime startedAt,
                          OffsetDateTime stoppedAt, String statusReason, boolean runnableTooLong, String logsHref) {

    public BatchJobRow {
        Objects.requireNonNull(awsJobId, "awsJobId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(state, "state");
    }
}
