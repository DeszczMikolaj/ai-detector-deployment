package detector.admin.web;

import detector.admin.application.port.OverviewPort;
import detector.admin.application.view.ActiveRunSummary;
import detector.admin.application.view.AlertItem;
import detector.admin.application.view.AuditEntry;
import detector.admin.application.view.ChampionCard;
import detector.admin.application.view.OverviewView;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.SamplesProgress;
import detector.admin.application.view.Severity;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Przegląd o sterowanej wersji stanu — do testów widoków bez atrap z profilu fake. */
public class StubOverviewPort implements OverviewPort {

    static final OffsetDateTime T0 = OffsetDateTime.parse("2026-12-14T08:00:00Z");

    public long version = 7;
    public boolean withRun = true;

    @Override
    public Optional<OverviewView> overview(long sinceVersion) {
        if (sinceVersion >= version) {
            return Optional.empty();
        }
        var champion = new ChampionCard("2", T0.minusDays(21), 0.9138, 0.0421, 0.5, "test-v1", "1",
                "pl_core_news_md-3.8.0");
        var run = withRun ? Optional.of(new ActiveRunSummary(3, RunStatus.GENERATING, "Generacja próbek AI", 2, 4,
                "spot", T0.minusMinutes(5))) : Optional.<ActiveRunSummary>empty();
        var alerts = List.of(
                new AlertItem(Severity.ERROR, "FAILED_CHUNKS", "Nieudane fragmenty generacji: 1", T0,
                        "/admin/runs/3/jobs"),
                new AlertItem(Severity.INFO, "PENDING_SAMPLES", "Próbki czekające na decyzję: 2", T0, null));
        var recent = List.of(new AuditEntry(T0, "admin", "RUN_STARTED", "run:3", null));
        return Optional.of(new OverviewView(version, Optional.of(champion), new SamplesProgress(1234, 50, 2), run,
                Optional.empty(), Optional.empty(), alerts, recent));
    }
}
