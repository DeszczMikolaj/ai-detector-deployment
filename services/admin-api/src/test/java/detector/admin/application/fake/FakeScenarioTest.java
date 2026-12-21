package detector.admin.application.fake;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.port.AuditFilter;
import detector.admin.application.port.JobFilter;
import detector.admin.application.port.NewSample;
import detector.admin.application.port.Pageable;
import detector.admin.application.port.RunPort;
import detector.admin.application.port.StartRun;
import detector.admin.application.view.AlertItem;
import detector.admin.application.view.AuditEntry;
import detector.admin.application.view.BatchState;
import detector.admin.application.view.JobKind;
import detector.admin.application.view.ModelRow;
import detector.admin.application.view.ModelStatus;
import detector.admin.application.view.PromotionKind;
import detector.admin.application.view.PromotionStatus;
import detector.admin.application.view.PromotionStatusView;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.RunStatusView;
import detector.admin.application.view.SampleType;
import detector.admin.application.view.StepCode;
import detector.admin.application.view.StepState;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Scenariusz demo: próbka → uruchomienie → raport z bramkami → promocja → przywrócenie (i gałęzie boczne). */
class FakeScenarioTest {

    private FakeAdminState state;
    private FakeSamplePort samples;
    private FakeRunPort runs;
    private FakeModelPort models;
    private FakeOverviewPort overview;
    private FakeAuditPort audit;

    static StartRun command(RunPort runs) {
        var form = runs.newRunForm();
        var template = form.templates().getFirst();
        return new StartRun(form.generators().getFirst().id(), template.id(), template.version(),
                detector.admin.application.port.JobQueue.SPOT);
    }

    @BeforeEach
    void setUp() {
        state = FakeAdminState.demo(2);
        samples = new FakeSamplePort(state);
        runs = new FakeRunPort(state);
        models = new FakeModelPort(state);
        overview = new FakeOverviewPort(state);
        audit = new FakeAuditPort(state);
    }

    /** Odpytuje status jak htmx (z wersją), aż uruchomienie osiągnie {@code target}; zwraca obserwowane odpowiedzi. */
    private List<RunStatusView> pollUntil(long runId, RunStatus target) {
        List<RunStatusView> seen = new ArrayList<>();
        long since = 0;
        for (int i = 0; i < 40; i++) {
            var view = runs.status(runId, since);
            if (view.isPresent()) {
                seen.add(view.get());
                since = view.get().version();
                if (view.get().status() == target) {
                    return seen;
                }
            }
        }
        throw new AssertionError("Uruchomienie nie osiągnęło " + target + "; widziane: " + seen.stream()
                .map(RunStatusView::status).toList());
    }

    /** Kolejne różne stany procedury aż do końcowego (polling jak w widoku co 2 s). */
    private List<PromotionStatusView> pollPromotion(long id) {
        List<PromotionStatusView> seen = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            var view = models.promotion(id);
            if (seen.isEmpty() || seen.getLast().status() != view.status()) {
                seen.add(view);
            }
            if (view.terminal()) {
                return seen;
            }
        }
        throw new AssertionError("Procedura nie zakończyła się: " + seen);
    }

    private String champion() {
        return models.list().stream().filter(m -> m.status() == ModelStatus.CHAMPION).map(ModelRow::version)
                .findFirst().orElseThrow();
    }

    private long runToDecision() {
        long runId = runs.start(command(runs), UUID.randomUUID());
        pollUntil(runId, RunStatus.GENERATING);
        runs.retryFailedChunks(runId);
        pollUntil(runId, RunStatus.AWAITING_DECISION);
        return runId;
    }

    @Test
    void demoDataIsConsistent() {
        var first = overview.overview(0).orElseThrow();

        assertThat(first.champion()).hasValueSatisfying(c -> assertThat(c.version()).isEqualTo("v2"));
        assertThat(first.samples().enough()).isTrue();
        assertThat(first.samples().pendingReview()).isEqualTo(2);
        assertThat(first.run()).isEmpty();
        assertThat(first.alerts()).extracting(AlertItem::code).containsExactly("PENDING_SAMPLES");
        assertThat(first.recent()).first().extracting(AuditEntry::action).isEqualTo("SAMPLE_ADDED");
        var ai = samples.detail(11);
        assertThat(ai.row().type()).isEqualTo(SampleType.AI);
        assertThat(ai.origin()).hasValueSatisfying(o -> assertThat(o.sampleId()).isEqualTo(1));
        assertThat(samples.detail(1).derived()).extracting(l -> l.sampleId()).containsExactly(11L, 12L);
        assertThat(samples.detail(10).rejection()).isPresent();
        assertThat(models.detail("v1").rollbackTarget()).isTrue();
        assertThat(models.detail("v2").evaluation()).isPresent();
        assertThat(runs.status(1, 0).orElseThrow().steps()).extracting(s -> s.state()).containsOnly(StepState.DONE);
    }

    @Test
    void fullScenarioFromSampleToPromotionAndRollback() {
        long v0 = overview.overview(0).orElseThrow().version();

        long sampleId = samples.add(new NewSample("Nowa próbka z demo: krótki tekst napisany przez człowieka.",
                "blog", null, null, null));
        samples.approve(sampleId);
        assertThat(overview.overview(v0)).isPresent();

        long runId = runs.start(command(runs), UUID.fromString(runs.newRunForm().idempotencyKey()));
        var toGeneration = pollUntil(runId, RunStatus.GENERATING);
        assertThat(toGeneration).extracting(RunStatusView::status)
                .containsExactly(RunStatus.QUEUED, RunStatus.VALIDATING, RunStatus.GENERATING);

        // Fragment generacji padł: uruchomienie stoi, panel pokazuje alert i nieudany job.
        long since = toGeneration.getLast().version();
        assertThat(runs.status(runId, since)).isEmpty();
        assertThat(runs.status(runId, since)).isEmpty();
        assertThat(runs.jobs(new JobFilter(runId, JobKind.GENERATE, BatchState.FAILED))).singleElement()
                .satisfies(j -> {
                    assertThat(j.chunkIndex()).isEqualTo(FakeRunPort.FAILING_CHUNK);
                    assertThat(j.attempt()).isEqualTo(2);
                });
        var during = overview.overview(0).orElseThrow();
        assertThat(during.alerts()).extracting(AlertItem::code).contains("FAILED_CHUNKS");
        assertThat(during.run()).hasValueSatisfying(r -> {
            assertThat(r.stepLabel()).isEqualTo("Generacja próbek AI");
            assertThat(r.total()).isEqualTo(FakeRunPort.CHUNKS);
        });

        runs.retryFailedChunks(runId);
        var toDecision = pollUntil(runId, RunStatus.AWAITING_DECISION);
        assertThat(toDecision.getLast().steps()).extracting(s -> s.code() + ":" + s.state())
                .containsExactly("VALIDATE:DONE", "GENERATE:DONE", "EXTRACT:DONE", "TRAIN:DONE", "EVALUATE:DONE",
                        "DECIDE:RUNNING");
        assertThat(toDecision.getLast().steps()).filteredOn(s -> s.code() == StepCode.GENERATE).singleElement()
                .satisfies(s -> assertThat(s.progressDone()).isEqualTo(FakeRunPort.CHUNKS));

        // Raport z bramkami i decyzja.
        var detail = models.detail("v3");
        assertThat(detail.promotable()).isTrue();
        assertThat(detail.evaluation()).hasValueSatisfying(r -> {
            assertThat(r.championVersion()).isEqualTo("v2");
            assertThat(r.gates()).hasSize(6).allMatch(g -> g.passed());
        });
        assertThat(overview.overview(0).orElseThrow().alerts()).extracting(AlertItem::code)
                .contains("AWAITING_DECISION");

        UUID key = UUID.randomUUID();
        long promotionId = models.promote("v3", "v2", "v3", key);
        assertThat(models.promote("v3", "v2", "v3", key)).isEqualTo(promotionId);
        assertThat(runs.status(runId, 0).orElseThrow().status()).isEqualTo(RunStatus.PROMOTING);
        assertThat(models.detail("v1").rollbackTarget()).as("w trakcie procedury").isFalse();

        var promotion = pollPromotion(promotionId);
        assertThat(promotion).extracting(PromotionStatusView::status)
                .containsExactly(PromotionStatus.RUNNING, PromotionStatus.DONE);
        assertThat(promotion.getFirst().lambdaVersion()).as("release-client zwraca wersję dopiero na końcu").isNull();
        assertThat(promotion.getFirst().finishedAt()).isEmpty();
        var done = models.promotion(promotionId);
        assertThat(done.kind()).isEqualTo(PromotionKind.PROMOTE);
        assertThat(done.lambdaVersion()).isEqualTo(15);
        assertThat(done.finishedAt()).hasValueSatisfying(f -> assertThat(f).isAfter(done.startedAt()));
        assertThat(champion()).isEqualTo("v3");
        var finished = runs.status(runId, 0).orElseThrow();
        assertThat(finished.status()).isEqualTo(RunStatus.PROMOTED);
        assertThat(finished.terminal()).isTrue();
        assertThat(finished.steps()).extracting(s -> s.state()).containsOnly(StepState.DONE);

        // Przywrócenie poprzedniego championa: test dymny istniejącej wersji, bez tworzenia nowej.
        long rollbackId = models.rollback("v2", UUID.randomUUID());
        assertThat(pollPromotion(rollbackId)).extracting(PromotionStatusView::status)
                .containsExactly(PromotionStatus.RUNNING, PromotionStatus.DONE);
        assertThat(models.promotion(rollbackId).kind()).isEqualTo(PromotionKind.ROLLBACK);
        assertThat(models.promotion(rollbackId).lambdaVersion()).isEqualTo(14);
        assertThat(champion()).isEqualTo("v2");
        assertThat(models.detail("v3").rollbackTarget()).isTrue();

        assertThat(audit.audit(AuditFilter.all(), new Pageable(0, 100, "at,desc")).items())
                .extracting(AuditEntry::action)
                .startsWith("MODEL_ROLLED_BACK", "MODEL_ROLLBACK_STARTED", "MODEL_PROMOTED")
                .contains("RUN_STARTED", "RUN_CHUNKS_RETRIED", "MODEL_REGISTERED", "SAMPLE_APPROVED");
    }

    @Test
    void rollbackToTheOldestModelFailsAndLeavesTheChampion() {
        long rollbackId = models.rollback("v1", UUID.randomUUID());

        var seen = pollPromotion(rollbackId);

        assertThat(seen).extracting(PromotionStatusView::status)
                .containsExactly(PromotionStatus.RUNNING, PromotionStatus.FAILED);
        var failed = seen.getLast();
        assertThat(failed.error()).hasValueSatisfying(e -> assertThat(e).contains("Test dymny", "11"));
        assertThat(failed.lambdaVersion()).isNull();
        assertThat(failed.finishedAt()).isPresent();
        assertThat(champion()).isEqualTo("v2");
        assertThat(models.detail("v1").rollbackTarget()).as("po błędzie można spróbować ponownie").isTrue();
        assertThat(audit.audit(AuditFilter.all(), new Pageable(0, 1, "at,desc")).items())
                .extracting(AuditEntry::action).containsExactly("MODEL_ROLLBACK_FAILED");
    }

    @Test
    void failedPromotionReturnsTheRunToDecision() {
        long runId = runToDecision();
        state.model("v3").smokeTestFailure = "Test dymny wersji Lambdy 15 nie przeszedł: oczekiwano modelu v3.";

        long promotionId = models.promote("v3", "v2", "v3", UUID.randomUUID());

        assertThat(pollPromotion(promotionId).getLast().status()).isEqualTo(PromotionStatus.FAILED);
        assertThat(champion()).isEqualTo("v2");
        assertThat(runs.status(runId, 0).orElseThrow().status()).isEqualTo(RunStatus.AWAITING_DECISION);
        assertThat(models.detail("v3").promotable()).as("decyzję można podjąć ponownie").isTrue();
        assertThat(audit.audit(AuditFilter.all(), new Pageable(0, 1, "at,desc")).items())
                .extracting(AuditEntry::action).containsExactly("MODEL_PROMOTION_FAILED");
    }

    @Test
    void rejectingTheChallengerEndsTheRun() {
        long runId = runToDecision();
        UUID key = UUID.randomUUID();

        models.reject("v3", "gorszy w domenie blog", key);
        models.reject("v3", "gorszy w domenie blog", key);

        assertThat(models.detail("v3").model().status()).isEqualTo(ModelStatus.REJECTED);
        assertThat(runs.status(runId, 0).orElseThrow().status()).isEqualTo(RunStatus.REJECTED);
        assertThat(champion()).isEqualTo("v2");
        assertThat(runs.newRunForm().canStart()).isTrue();
    }

    @Test
    void cancellingWhileAwaitingDecisionSkipsTheDecision() {
        long runId = runToDecision();

        runs.cancel(runId);

        var view = runs.status(runId, 0).orElseThrow();
        assertThat(view.status()).isEqualTo(RunStatus.CANCELLED);
        assertThat(view.steps().getLast().state()).isEqualTo(StepState.SKIPPED);
        assertThat(runs.jobs(new JobFilter(runId, null, BatchState.RUNNING))).isEmpty();
    }

    @Test
    void cancellingDuringGenerationFailsRunningJobs() {
        long runId = runs.start(command(runs), UUID.randomUUID());
        pollUntil(runId, RunStatus.GENERATING);

        runs.cancel(runId);

        assertThat(runs.jobs(JobFilter.ofRun(runId))).filteredOn(j -> j.kind() == JobKind.GENERATE)
                .extracting(j -> j.state()).containsOnly(BatchState.FAILED);
        assertThat(runs.status(runId, 0).orElseThrow().steps()).extracting(s -> s.state())
                .containsExactly(StepState.DONE, StepState.SKIPPED, StepState.SKIPPED, StepState.SKIPPED,
                        StepState.SKIPPED, StepState.SKIPPED);
    }

    @Test
    void startNeedsEnoughValidatedSamples() {
        state.samples.values().forEach(s -> s.status = detector.admin.application.view.SampleStatus.PENDING);

        assertThat(runs.newRunForm().canStart()).isFalse();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runs.start(command(runs), UUID.randomUUID()))
                .isInstanceOfSatisfying(detector.admin.application.port.ConflictException.class,
                        e -> assertThat(e.code()).isEqualTo("INVALID_STATE"));
    }

    @Test
    void samplePagesSortByTokenCountAndCreation() {
        var byTokens = samples.page(detector.admin.application.port.SampleFilter.all(),
                new Pageable(0, 100, "tokenCount,desc")).items();
        var byCreation = samples.page(new detector.admin.application.port.SampleFilter(null, SampleType.HUMAN,
                "publicystyka"), new Pageable(0, 100, "createdAt")).items();

        assertThat(byTokens).extracting(r -> r.tokenCount()).isSortedAccordingTo((a, b) -> Integer.compare(b, a));
        assertThat(byCreation).extracting(r -> r.domain()).containsOnly("publicystyka");
        assertThat(byCreation).extracting(r -> r.createdAt()).isSorted();
    }
}
