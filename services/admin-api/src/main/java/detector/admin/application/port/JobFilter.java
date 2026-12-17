package detector.admin.application.port;

import detector.admin.application.view.BatchState;
import detector.admin.application.view.JobKind;

/** Filtr listy jobów AWS Batch (A8); {@code null} w polu = bez filtra. */
public record JobFilter(Long runId, JobKind kind, BatchState state) {

    public static JobFilter all() {
        return new JobFilter(null, null, null);
    }

    public static JobFilter ofRun(long runId) {
        return new JobFilter(runId, null, null);
    }
}
