package detector.admin.application.fake;

import detector.admin.application.port.OverviewPort;
import detector.admin.application.view.ActiveRunSummary;
import detector.admin.application.view.AlertItem;
import detector.admin.application.view.AuditEntry;
import detector.admin.application.view.ChampionCard;
import detector.admin.application.view.OverviewView;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.SampleStatus;
import detector.admin.application.view.SamplesProgress;
import detector.admin.application.view.Severity;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Atrapa {@link OverviewPort}. Drift poza prototypem (U-17): tygodnie zawsze puste. */
final class FakeOverviewPort implements OverviewPort {

    static final int RECENT = 5;

    private final FakeAdminState state;

    FakeOverviewPort(FakeAdminState state) {
        this.state = state;
    }

    @Override
    public Optional<OverviewView> overview(long sinceVersion) {
        synchronized (state) {
            if (state.version() <= sinceVersion) {
                return Optional.empty();
            }
            var champion = state.champion().map(m -> new ChampionCard(m.version, m.championFrom, m.rocAuc,
                    m.fprAtAiMin, 0.5, "test-v1", FakeModel.FEATURE_SCHEMA, FakeModel.SPACY_MODEL));
            long pending = state.samples.values().stream().filter(s -> s.status == SampleStatus.PENDING).count();
            var samples = new SamplesProgress((int) state.validatedHumanSamples(), FakeAdminState.REQUIRED_SAMPLES,
                    (int) pending);
            var run = state.activeRun().map(this::summary);
            return Optional.of(new OverviewView(state.version(), champion, samples, run, Optional.empty(),
                    Optional.empty(), alerts(pending), recent()));
        }
    }

    private ActiveRunSummary summary(FakeRun run) {
        var view = new FakeRunPort(state).view(run);
        var current = view.steps().stream().filter(s -> s.startedAt() != null && s.finishedAt() == null)
                .reduce((first, second) -> second);
        return new ActiveRunSummary(run.id, run.status, current.map(s -> s.label()).orElse("W kolejce"),
                current.map(s -> s.progressDone()).orElse(null), current.map(s -> s.progressTotal()).orElse(null),
                run.queue(), run.createdAt);
    }

    private List<AlertItem> alerts(long pending) {
        List<AlertItem> alerts = new ArrayList<>();
        state.activeRun().ifPresent(run -> {
            if (run.failedChunks > 0) {
                alerts.add(new AlertItem(Severity.ERROR, "FAILED_CHUNKS", "Nieudane fragmenty generacji: "
                        + run.failedChunks, state.now(), "/admin/runs/" + run.id + "/jobs"));
            }
            if (run.status == RunStatus.AWAITING_DECISION) {
                state.models.values().stream().filter(m -> run.id == (m.runId == null ? -1 : m.runId)).findFirst()
                        .ifPresent(m -> alerts.add(new AlertItem(Severity.INFO, "AWAITING_DECISION",
                                "Challenger v" + m.version + " czeka na decyzję", state.now(),
                                "/admin/models/" + m.version)));
            }
        });
        if (pending > 0) {
            alerts.add(new AlertItem(Severity.INFO, "PENDING_SAMPLES", "Próbki czekające na decyzję: " + pending,
                    state.now(), "/admin/samples?status=PENDING"));
        }
        return alerts;
    }

    private List<AuditEntry> recent() {
        int size = state.audit.size();
        List<AuditEntry> recent = new ArrayList<>(state.audit.subList(Math.max(0, size - RECENT), size));
        java.util.Collections.reverse(recent);
        return recent;
    }
}
