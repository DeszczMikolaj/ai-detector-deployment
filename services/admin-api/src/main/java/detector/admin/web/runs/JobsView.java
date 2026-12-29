package detector.admin.web.runs;

import detector.admin.application.view.BatchJobRow;
import detector.admin.application.view.BatchState;
import detector.admin.application.view.JobKind;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.RunStatusView;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.List;

/**
 * Lista zadań AWS Batch jednego uruchomienia (WF-P-11). Port nie daje wersji listy, a zmiana stanu zadania nie musi
 * podnosić wersji uruchomienia, więc wersją jest skrót treści (jak w przeglądzie, D9).
 *
 * @param version        skrót stanu uruchomienia i wierszy, zawsze dodatni
 * @param retryAvailable flaga włączona, trwa generacja i co najmniej jedna porcja ma stan {@code FAILED}
 */
public record JobsView(long runId, RunStatus status, long version, List<BatchJobRow> jobs, boolean retryAvailable) {

    public JobsView {
        jobs = List.copyOf(jobs);
    }

    static JobsView of(RunStatusView run, List<BatchJobRow> jobs, boolean retryEnabled) {
        boolean retry = retryEnabled && run.status() == RunStatus.GENERATING
                && jobs.stream().anyMatch(j -> j.kind() == JobKind.GENERATE && j.state() == BatchState.FAILED);
        return new JobsView(run.id(), run.status(), digest(run.status() + "|" + retry + "|" + jobs), jobs, retry);
    }

    public boolean terminal() {
        return status.terminal();
    }

    /** Czas pracy zakończonego zadania; {@code null}, gdy zadanie trwa albo nie wystartowało. */
    public static Duration worked(BatchJobRow job) {
        return job.startedAt() == null || job.stoppedAt() == null ? null
                : Duration.between(job.startedAt(), job.stoppedAt());
    }

    private static long digest(String content) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
            return Math.max(1, ByteBuffer.wrap(hash).getLong() & Long.MAX_VALUE);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
