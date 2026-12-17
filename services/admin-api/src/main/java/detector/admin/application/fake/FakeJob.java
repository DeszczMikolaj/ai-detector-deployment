package detector.admin.application.fake;

import detector.admin.application.view.BatchJobRow;
import detector.admin.application.view.BatchState;
import detector.admin.application.view.JobKind;
import java.time.OffsetDateTime;

/** Job AWS Batch w atrapie. */
final class FakeJob {

    final String awsJobId;
    final long runId;
    final JobKind kind;
    final String queue;
    final Integer chunkIndex;
    final Integer chunkTotal;
    final OffsetDateTime createdAt;
    BatchState state = BatchState.RUNNING;
    int attempt = 1;
    OffsetDateTime startedAt;
    OffsetDateTime stoppedAt;
    String statusReason;

    FakeJob(String awsJobId, long runId, JobKind kind, String queue, Integer chunkIndex, Integer chunkTotal,
            OffsetDateTime createdAt) {
        this.awsJobId = awsJobId;
        this.runId = runId;
        this.kind = kind;
        this.queue = queue;
        this.chunkIndex = chunkIndex;
        this.chunkTotal = chunkTotal;
        this.createdAt = createdAt;
        this.startedAt = createdAt;
    }

    void finish(BatchState finalState, OffsetDateTime at, String reason) {
        state = finalState;
        stoppedAt = at;
        statusReason = reason;
    }

    BatchJobRow row() {
        return new BatchJobRow(awsJobId, kind, queue, state, attempt, chunkIndex, chunkTotal, createdAt, startedAt,
                stoppedAt, statusReason, false, null);
    }
}
