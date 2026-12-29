package detector.admin.application.fake;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.JobFilter;
import detector.admin.application.port.RunPort;
import detector.admin.application.port.StartRun;
import detector.admin.application.port.ValidationException;
import detector.admin.application.view.BatchJobRow;
import detector.admin.application.view.BatchState;
import detector.admin.application.view.JobKind;
import detector.admin.application.view.ModelStatus;
import detector.admin.application.view.NewRunForm;
import detector.admin.application.view.Precondition;
import detector.admin.application.view.PromptTemplateOption;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.RunStatusView;
import detector.admin.application.view.RunStep;
import detector.admin.application.view.StepCode;
import detector.admin.application.view.StepState;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Atrapa {@link RunPort}. Uruchomienie przechodzi kolejne etapy przy co {@code runTickEvery}-tym wywołaniu
 * {@link #status}. W etapie generacji jeden fragment (chunk) kończy się błędem — dopiero „Ponów nieudane fragmenty”
 * pozwala iść dalej (scenariusz widoku A8). Po ewaluacji powstaje challenger z raportem i uruchomienie czeka na
 * decyzję administratora.
 */
final class FakeRunPort implements RunPort {

    /** Etapy po kolejce, w kolejności; indeks = indeks kroku w {@link #STEPS}. */
    static final List<RunStatus> STAGES = List.of(RunStatus.VALIDATING, RunStatus.GENERATING, RunStatus.EXTRACTING,
            RunStatus.TRAINING, RunStatus.EVALUATING, RunStatus.AWAITING_DECISION);
    static final List<StepCode> STEPS = List.of(StepCode.VALIDATE, StepCode.GENERATE, StepCode.EXTRACT,
            StepCode.TRAIN, StepCode.EVALUATE, StepCode.DECIDE);
    static final List<String> LABELS = List.of("Walidacja próbek", "Generacja próbek AI", "Ekstrakcja cech",
            "Trening", "Ewaluacja", "Decyzja administratora");
    private static final List<JobKind> KINDS = List.of(JobKind.VALIDATE, JobKind.GENERATE, JobKind.EXTRACT,
            JobKind.TRAIN, JobKind.EVALUATE);
    static final String TEST_SET = "test-2026-11";
    static final int CHUNKS = 4;
    static final int FAILING_CHUNK = 2;
    static final List<PromptTemplateOption> TEMPLATES = List.of(
            new PromptTemplateOption("rewrite", 3, "rewrite", "Przeredagowanie tekstu ludzkiego",
                    "temperatura 0,7; top-p 0,9"),
            new PromptTemplateOption("continue", 2, "continuation", "Kontynuacja początku tekstu",
                    "temperatura 0,8; do 600 tokenów"));

    private final FakeAdminState state;

    FakeRunPort(FakeAdminState state) {
        this.state = state;
    }

    @Override
    public NewRunForm newRunForm() {
        synchronized (state) {
            var generators = state.catalog.stream().filter(g -> g.active()).toList();
            return new NewRunForm(preconditions(), generators, TEMPLATES, (int) state.validatedHumanSamples(), 50,
                    "ok. 40 min na kolejce spot (szacunek atrapy)", state.nextFormKey());
        }
    }

    /** Te same pięć warunków, etykiety i kolejność co {@code RunAdapter} (etap IV, podrozdz. 7.6). */
    private List<Precondition> preconditions() {
        long generators = state.catalog.stream().filter(g -> g.active()).count();
        long validated = state.validatedHumanSamples();
        var active = state.activeRun();
        return List.of(
                new Precondition("SAMPLES", "Co najmniej " + FakeAdminState.REQUIRED_SAMPLES
                        + " nowych zweryfikowanych próbek ludzkich", validated >= FakeAdminState.REQUIRED_SAMPLES,
                        validated + " / " + FakeAdminState.REQUIRED_SAMPLES),
                new Precondition("NO_ACTIVE_RUN", "Brak trwającego uruchomienia", active.isEmpty(),
                        active.map(r -> "uruchomienie #" + r.id).orElse(null)),
                new Precondition("TEST_SET", "Zamrożony zbiór testowy w bieżącym schemacie cech", true, TEST_SET),
                new Precondition("GENERATOR", "Aktywny generator w katalogu", generators > 0,
                        "aktywnych: " + generators),
                new Precondition("TEMPLATE", "Aktywny szablon promptu", !TEMPLATES.isEmpty(),
                        "aktywnych: " + TEMPLATES.size()));
    }

    @Override
    public long start(StartRun command, UUID idempotencyKey) {
        synchronized (state) {
            var replayed = state.replay(idempotencyKey, command);
            if (replayed.isPresent()) {
                return replayed.get();
            }
            var generator = state.catalog.stream().filter(g -> g.id() == command.generatorId() && g.active())
                    .findFirst().orElseThrow(() -> ValidationException.of("generatorId", "NOT_FOUND"));
            var template = TEMPLATES.stream()
                    .filter(t -> t.id().equals(command.templateId()) && t.version() == command.templateVersion())
                    .findFirst().orElseThrow(() -> ValidationException.of("templateId", "NOT_FOUND"));
            state.activeRun().ifPresent(r -> {
                throw new ConflictException(ConflictException.RUN_ACTIVE, "Trwa uruchomienie #" + r.id);
            });
            if (!preconditions().stream().allMatch(Precondition::met)) {
                throw new ConflictException(ConflictException.INVALID_STATE, "Warunki startu nie są spełnione");
            }
            var run = new FakeRun(state.nextRunId++, command, generator.family() + "-" + generator.version(),
                    template.mode(), state.now());
            run.version = state.bump();
            state.runs.put(run.id, run);
            state.remember(idempotencyKey, command, run.id);
            state.audit("RUN_STARTED", "run:" + run.id, "kolejka " + run.queue());
            return run.id;
        }
    }

    @Override
    public Optional<RunStatusView> status(long id, long sinceVersion) {
        synchronized (state) {
            var run = state.run(id);
            if (run.status.active() && run.status != RunStatus.AWAITING_DECISION
                    && run.status != RunStatus.PROMOTING && run.failedChunks == 0
                    && state.shouldAdvance(++run.statusCalls)) {
                advance(run);
            }
            return run.version > sinceVersion ? Optional.of(view(run)) : Optional.empty();
        }
    }

    /** Przejście do następnego etapu: kończy joby bieżącego, zleca joby następnego. */
    private void advance(FakeRun run) {
        var now = state.now();
        if (run.reached >= 0) {
            run.stepFinished[run.reached] = now;
            run.jobs.stream().filter(j -> j.state == BatchState.RUNNING)
                    .forEach(j -> j.finish(BatchState.SUCCEEDED, now, "Essential container in task exited"));
        }
        run.reached++;
        run.status = STAGES.get(run.reached);
        run.stepStarted[run.reached] = now;
        if (run.reached < KINDS.size()) {
            submitJobs(run, KINDS.get(run.reached));
        } else {
            createChallenger(run);
        }
        run.version = state.bump();
    }

    private void submitJobs(FakeRun run, JobKind kind) {
        var now = state.now();
        int count = kind == JobKind.GENERATE ? CHUNKS : 1;
        for (int i = 0; i < count; i++) {
            var job = new FakeJob("fake-%d-%s-%d".formatted(run.id, kind.name().toLowerCase(java.util.Locale.ROOT), i),
                    run.id, kind, run.queue(), count > 1 ? i : null, count > 1 ? count : null, now);
            if (state.failingChunk && kind == JobKind.GENERATE && i == FAILING_CHUNK) {
                job.attempt = 2;
                job.finish(BatchState.FAILED, now, "Host EC2 (Spot) zatrzymany — wyczerpane próby");
                run.failedChunks++;
            }
            run.jobs.add(job);
        }
    }

    private void createChallenger(FakeRun run) {
        String champion = state.champion().map(m -> m.version).orElse(null);
        String version = nextVersion(state.models.keySet());
        var model = new FakeModel(version, ModelStatus.CHALLENGER, state.now(), run.id,
                FakeDemoData.report(champion, version, true));
        model.rocAuc = 0.934;
        model.fprAtAiMin = 0.041;
        state.models.put(version, model);
        state.audit("MODEL_REGISTERED", "model:" + version, "z uruchomienia #" + run.id);
    }

    /**
     * Kolejna wersja w formacie rejestru ({@code ^v[1-9][0-9]*(\.[1-9][0-9]*)?$}, schemat R02): nowy model z
     * uruchomienia dostaje następny numer główny, np. po {@code v2} i {@code v1.1} — {@code v3}.
     */
    static String nextVersion(Collection<String> versions) {
        int major = versions.stream()
                .mapToInt(v -> Integer.parseInt(v.substring(1).split("\\.", 2)[0]))
                .max().orElse(0);
        return "v" + (major + 1);
    }

    RunStatusView view(FakeRun run) {
        List<RunStep> steps = new ArrayList<>();
        boolean decided = run.status == RunStatus.PROMOTING || run.status == RunStatus.PROMOTED
                || run.status == RunStatus.REJECTED;
        for (int i = 0; i < STEPS.size(); i++) {
            StepState stepState;
            if (decided || i < run.reached) {
                stepState = StepState.DONE;
            } else if (i == run.reached) {
                stepState = switch (run.status) {
                    case CANCELLED -> StepState.SKIPPED;
                    case FAILED -> StepState.FAILED;
                    default -> StepState.RUNNING;
                };
            } else {
                stepState = run.status.terminal() ? StepState.SKIPPED : StepState.PENDING;
            }
            Integer done = null;
            Integer total = null;
            if (STEPS.get(i) == StepCode.GENERATE && run.reached >= i) {
                total = CHUNKS;
                done = (int) run.jobs.stream()
                        .filter(j -> j.kind == JobKind.GENERATE && j.state == BatchState.SUCCEEDED).count();
            }
            steps.add(new RunStep(STEPS.get(i), LABELS.get(i), stepState, run.stepStarted[i], run.stepFinished[i],
                    done, total));
        }
        return new RunStatusView(run.id, run.version, run.status, run.status.terminal(), steps, run.generator,
                run.mode, String.valueOf(run.command.templateVersion()), run.queue(), run.createdAt,
                FakeAdminState.ACTOR, Optional.ofNullable(run.failure));
    }

    @Override
    public List<BatchJobRow> jobs(JobFilter filter) {
        synchronized (state) {
            return state.runs.values().stream()
                    .filter(r -> filter.runId() == null || r.id == filter.runId())
                    .flatMap(r -> r.jobs.stream())
                    .filter(j -> filter.kind() == null || j.kind == filter.kind())
                    .filter(j -> filter.state() == null || j.state == filter.state())
                    .map(FakeJob::row)
                    .toList();
        }
    }

    @Override
    public void cancel(long id) {
        synchronized (state) {
            var run = state.run(id);
            if (run.status.terminal() || run.status == RunStatus.PROMOTING) {
                throw new ConflictException(ConflictException.INVALID_STATE, "Uruchomienia #" + id
                        + " nie można anulować w stanie " + run.status);
            }
            var now = state.now();
            run.jobs.stream().filter(j -> j.state == BatchState.RUNNING)
                    .forEach(j -> j.finish(BatchState.FAILED, now, "Anulowane przez administratora"));
            run.status = RunStatus.CANCELLED;
            run.version = state.bump();
            state.audit("RUN_CANCELLED", "run:" + id, null);
        }
    }

    @Override
    public void retryFailedChunks(long id) {
        synchronized (state) {
            var run = state.run(id);
            if (run.failedChunks == 0 || run.status.terminal()) {
                throw new ConflictException(ConflictException.INVALID_STATE, "Brak nieudanych fragmentów do ponowienia");
            }
            run.jobs.stream().filter(j -> j.state == BatchState.FAILED).forEach(j -> {
                j.attempt++;
                j.state = BatchState.RUNNING;
                j.stoppedAt = null;
                j.statusReason = null;
            });
            run.failedChunks = 0;
            run.version = state.bump();
            state.audit("RUN_CHUNKS_RETRIED", "run:" + id, null);
        }
    }
}
