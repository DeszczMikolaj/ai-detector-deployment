package detector.admin.web.release;

import detector.admin.application.view.InferenceReleaseRow;
import detector.admin.application.view.ReleaseStatus;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** Wiersz historii wydań z czasami w strefie panelu (Europe/Warsaw). */
public record ReleaseRowView(InferenceReleaseRow row, String started, String startedIso, String finished) {

    static final ZoneId ZONE = ZoneId.of("Europe/Warsaw");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZONE);

    static ReleaseRowView of(InferenceReleaseRow row) {
        return new ReleaseRowView(row, TIME.format(row.startedAt()), row.startedAt().toString(),
                row.finishedAt() == null ? null : TIME.format(row.finishedAt()));
    }

    public boolean running() {
        return row.status() == ReleaseStatus.RUNNING;
    }

    /** Zmiana aliasu do pokazania, np. {@code 8 → 9}; {@code null}, gdy aliasu nie przełączono. */
    public String change() {
        return row.toVersion() == null ? null : row.fromVersion() + " → " + row.toVersion();
    }
}
