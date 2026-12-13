package detector.admin.application.view;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Przegląd (A2). {@code version} — wersja stanu do pollingu ({@code sinceVersion}). */
public record OverviewView(long version, Optional<ChampionCard> champion, SamplesProgress samples,
                           Optional<ActiveRunSummary> run, Optional<DriftWeek> week, Optional<DriftWeek> previousWeek,
                           List<AlertItem> alerts, List<AuditEntry> recent) {

    public OverviewView {
        Objects.requireNonNull(champion, "champion");
        Objects.requireNonNull(samples, "samples");
        Objects.requireNonNull(run, "run");
        Objects.requireNonNull(week, "week");
        Objects.requireNonNull(previousWeek, "previousWeek");
        alerts = List.copyOf(alerts);
        recent = List.copyOf(recent);
    }
}
