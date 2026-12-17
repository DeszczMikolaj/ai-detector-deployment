package detector.admin.application.fake;

import detector.admin.application.port.StartRun;
import detector.admin.application.view.RunStatus;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Uruchomienie w atrapie. {@code reached} — indeks ostatnio osiągniętego etapu w {@link FakeRunPort#STAGES}
 * ({@code -1} w kolejce).
 */
final class FakeRun {

    final long id;
    final StartRun command;
    final String generator;
    final String mode;
    final OffsetDateTime createdAt;
    RunStatus status = RunStatus.QUEUED;
    int reached = -1;
    long version;
    int statusCalls;
    int failedChunks;
    String failure;
    final OffsetDateTime[] stepStarted = new OffsetDateTime[FakeRunPort.STAGES.size()];
    final OffsetDateTime[] stepFinished = new OffsetDateTime[FakeRunPort.STAGES.size()];
    final List<FakeJob> jobs = new ArrayList<>();

    FakeRun(long id, StartRun command, String generator, String mode, OffsetDateTime createdAt) {
        this.id = id;
        this.command = command;
        this.generator = generator;
        this.mode = mode;
        this.createdAt = createdAt;
    }

    String queue() {
        return command.queue().name().toLowerCase(java.util.Locale.ROOT);
    }
}
