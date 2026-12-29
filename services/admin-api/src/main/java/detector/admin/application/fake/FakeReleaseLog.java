package detector.admin.application.fake;

import detector.admin.application.audit.CurrentActor;
import detector.admin.application.port.ConflictException;
import detector.admin.application.port.ReleaseLogPort;
import detector.admin.application.view.InferenceReleaseRow;
import detector.admin.application.view.ReleaseKind;
import detector.admin.application.view.ReleaseStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** {@link ReleaseLogPort} w pamięci dla profilu {@code fake} (także {@code demo} bez bazy). */
final class FakeReleaseLog implements ReleaseLogPort {

    private final List<InferenceReleaseRow> rows = new ArrayList<>();

    @Override
    public synchronized long start(ReleaseKind kind, String imageTag) {
        if (rows.stream().anyMatch(r -> r.status() == ReleaseStatus.RUNNING)) {
            throw new ConflictException(ConflictException.INVALID_STATE, "Trwa inne wydanie usługi oceny");
        }
        long id = rows.size() + 1L;
        rows.add(new InferenceReleaseRow(id, kind, imageTag, ReleaseStatus.RUNNING, null, null, null,
                CurrentActor.SYSTEM_NAME, Instant.now(), null));
        return id;
    }

    @Override
    public synchronized void succeed(long id, String fromVersion, String toVersion) {
        finish(id, ReleaseStatus.SUCCEEDED, fromVersion, toVersion, null);
    }

    @Override
    public synchronized void fail(long id, String error) {
        finish(id, ReleaseStatus.FAILED, null, null, error);
    }

    @Override
    public synchronized int abandonRunning(String error) {
        List<Long> running = rows.stream().filter(r -> r.status() == ReleaseStatus.RUNNING)
                .map(InferenceReleaseRow::id).toList();
        running.forEach(id -> fail(id, error));
        return running.size();
    }

    @Override
    public synchronized Optional<String> running() {
        return rows.stream().filter(r -> r.status() == ReleaseStatus.RUNNING).findFirst()
                .map(r -> "wydanie usługi oceny #" + r.id());
    }

    @Override
    public synchronized List<InferenceReleaseRow> recent(int limit) {
        return rows.stream().sorted(Comparator.comparingLong(InferenceReleaseRow::id).reversed()).limit(limit)
                .toList();
    }

    private void finish(long id, ReleaseStatus status, String from, String to, String error) {
        for (int i = 0; i < rows.size(); i++) {
            InferenceReleaseRow r = rows.get(i);
            if (r.id() == id && r.status() == ReleaseStatus.RUNNING) {
                rows.set(i, new InferenceReleaseRow(id, r.kind(), r.imageTag(), status, from, to, error, r.actor(),
                        r.startedAt(), Instant.now()));
            }
        }
    }
}
