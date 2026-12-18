package detector.admin.persistence.adminui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.champion.ChampionAliasReconciler;
import detector.admin.application.champion.ChampionSync;
import detector.admin.application.port.NewSample;
import detector.admin.application.view.AlertItem;
import detector.admin.application.view.OverviewView;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.Severity;
import detector.admin.persistence.DbFixtures;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** Dane przeglądu stanu z tab. 30 etapu IV: champion, licznik N, aktywne uruchomienie, alerty i wersja. */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
@Transactional
class OverviewAdapterTest {

    @Autowired OverviewAdapter overview;
    @Autowired SampleAdapter samples;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ChampionAliasReconciler reconciler;
    DbFixtures db;

    @BeforeEach
    void setUp() {
        db = new DbFixtures(jdbc);
        when(reconciler.lastResult()).thenReturn(new ChampionSync(ChampionSync.Status.UNKNOWN, "AWS wyłączony", null,
                null, null));
    }

    private OverviewView view() {
        return overview.overview(0).orElseThrow();
    }

    private static AlertItem alert(OverviewView view, String code) {
        return view.alerts().stream().filter(a -> a.code().equals(code)).findFirst().orElseThrow();
    }

    @Test
    void emptyRegistryRaisesNoChampionAndReadsN() {
        var view = view();

        assertThat(view.champion()).isEmpty();
        assertThat(view.run()).isEmpty();
        assertThat(alert(view, "NO_CHAMPION").severity()).isEqualTo(Severity.WARNING);
        assertThat(view.samples().requiredN()).isEqualTo(50);
    }

    @Test
    void versionChangesWithDataAndPendingSamplesAreAlerted() {
        long before = view().version();

        samples.add(new NewSample("Nowa próbka zmienia przegląd stanu.", null, null, null, null));

        var after = view();
        assertThat(after.version()).isNotEqualTo(before);
        assertThat(overview.overview(after.version())).isEmpty();
        assertThat(after.samples().pendingReview()).isPositive();
        assertThat(alert(after, "PENDING_SAMPLES").href()).isEqualTo("/admin/samples?status=PENDING");
        assertThat(after.recent()).first().satisfies(e -> assertThat(e.action()).isEqualTo("SAMPLE_ADDED"));
    }

    @Test
    void newSamplesSkipTestReserveAndSamplesOfTrainedModels() {
        int base = view().samples().validatedUnused();
        long counted = db.humanSample();
        long reserve = db.humanSample();
        jdbc.update("UPDATE core.sample SET split_bucket = 12 WHERE id = ?", reserve);
        long trained = db.humanSample();
        long snapshot = jdbc.queryForObject("""
                INSERT INTO ml.dataset_snapshot (purpose, name, feature_schema_id, pool_policy, split_policy, sample_count)
                VALUES ('train', 'train-run-1', ?, '{}', '{}', 1) RETURNING id""", Long.class, db.featureSchemaV2());
        jdbc.update("INSERT INTO ml.dataset_snapshot_member (snapshot_id, sample_id, split) VALUES (?, ?, 'train')",
                snapshot, trained);
        long model = db.model("v2", "challenger");
        jdbc.update("UPDATE ml.model_registry SET train_snapshot_id = ? WHERE id = ?", snapshot, model);

        assertThat(view().samples().validatedUnused()).isEqualTo(base + 1);
        assertThat(counted).isPositive();
    }

    @Test
    void championCardComesFromPromotionAndEvaluationReport() {
        long model = db.model("v1.1", "champion");
        var view = view();
        assertThat(view.champion()).isEmpty();
        assertThat(alert(view, "CHAMPION_REPORT_MISSING").href()).isEqualTo("/admin/models/v1.1");

        jdbc.update("""
                INSERT INTO ml.model_promotion (kind, to_model_id, status, idempotency_key, lambda_version, finished_at)
                VALUES ('import', ?, 'DONE', gen_random_uuid(), 7, '2026-12-17 10:00:00+00')""", model);
        long testSet = db.testSnapshot("test-2026-11", true, false);
        long report = jdbc.queryForObject("""
                INSERT INTO ml.evaluation_report (challenger_model_id, test_snapshot_id, promotable, gates, report_s3_uri,
                                                  report_sha256)
                VALUES (?, ?, true, '[]', 's3://bucket/models/v1.1/evaluation-report.json', ?) RETURNING id""",
                Long.class, model, testSet, DbFixtures.sha256("report"));
        for (var metric : new Object[][] {{"roc_auc", 0.962}, {"fpr_at_ai_min", 0.039}, {"ai_min", 0.598}}) {
            jdbc.update("""
                    INSERT INTO ml.evaluation_metric (report_id, model_id, metric_name, slice_type, n, value)
                    VALUES (?, ?, ?, 'ALL', 3576, ?)""", report, model, metric[0], metric[1]);
        }

        var card = view().champion().orElseThrow();
        assertThat(card.version()).isEqualTo("v1.1");
        assertThat(card.promotedAt().toInstant()).isEqualTo(Instant.parse("2026-12-17T10:00:00Z"));
        assertThat(card.rocAuc()).isEqualTo(0.962);
        assertThat(card.fprAtAiMin()).isEqualTo(0.039);
        assertThat(card.aiMin()).isEqualTo(0.598);
        assertThat(card.testSet()).isEqualTo("test-2026-11");
        assertThat(card.featureSchemaVersion()).isEqualTo("2");
        assertThat(card.spacyModel()).isEqualTo("pl_core_news_md");
        assertThat(view().alerts()).extracting(AlertItem::code).doesNotContain("NO_CHAMPION", "CHAMPION_REPORT_MISSING");
    }

    @Test
    void activeRunShowsStepAndJobAlerts() {
        long run = db.run("AWAITING_DECISION");
        long challenger = db.model("v3", "challenger");
        jdbc.update("UPDATE ml.pipeline_run SET current_step = 'DECIDE', challenger_model_id = ? WHERE id = ?",
                challenger, run);
        jdbc.update("""
                INSERT INTO ml.pipeline_job (aws_job_id, run_id, step_code, kind, queue, state, updated_at) VALUES
                    ('job-failed', ?, 'GENERATE', 'GENERATE', 'spot', 'FAILED', now()),
                    ('job-stuck', ?, 'GENERATE', 'GENERATE', 'spot', 'RUNNABLE', now() - interval '1 hour')""", run, run);

        var view = view();
        var summary = view.run().orElseThrow();
        assertThat(summary.runId()).isEqualTo(run);
        assertThat(summary.status()).isEqualTo(RunStatus.AWAITING_DECISION);
        assertThat(summary.stepLabel()).isEqualTo("Decyzja administratora");
        assertThat(summary.queue()).isEqualTo("spot");
        assertThat(alert(view, "AWAITING_DECISION").href()).isEqualTo("/admin/models/v3");
        assertThat(alert(view, "FAILED_CHUNKS").severity()).isEqualTo(Severity.ERROR);
        assertThat(alert(view, "RUNNABLE_TOO_LONG").href()).isEqualTo("/admin/runs/" + run + "/jobs");
    }

    @Test
    void queuedRunWithoutStepIsWaiting() {
        db.run("QUEUED");

        assertThat(view().run()).hasValueSatisfying(r -> assertThat(r.stepLabel()).isEqualTo("W kolejce"));
    }

    @Test
    void aliasOutOfSyncIsAnError() {
        when(reconciler.lastResult()).thenReturn(new ChampionSync(ChampionSync.Status.OUT_OF_SYNC,
                "Alias champion niezgodny z rejestrem", null, null, Instant.parse("2026-12-15T10:00:00Z")));

        var alias = alert(view(), "ALIAS_MISMATCH");
        assertThat(alias.severity()).isEqualTo(Severity.ERROR);
        assertThat(alias.message()).isEqualTo("Alias champion niezgodny z rejestrem");
        assertThat(alias.since().toInstant()).isEqualTo(Instant.parse("2026-12-15T10:00:00Z"));
    }

    @Test
    void versionIsPositiveAndStableForTheSameContent() {
        var first = view();
        var second = view();

        assertThat(first.version()).isPositive().isEqualTo(second.version());
        assertThat(OverviewAdapter.version(first)).isPositive();
    }
}
