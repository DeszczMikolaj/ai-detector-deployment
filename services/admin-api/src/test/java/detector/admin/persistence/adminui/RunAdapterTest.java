package detector.admin.persistence.adminui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.audit.CurrentActor;
import detector.admin.application.port.BatchJobPort;
import detector.admin.application.port.BatchJobRequest;
import detector.admin.application.port.ConflictException;
import detector.admin.application.port.ExternalServiceException;
import detector.admin.application.port.JobFilter;
import detector.admin.application.port.JobQueue;
import detector.admin.application.port.StartRun;
import detector.admin.application.port.ValidationException;
import detector.admin.application.view.BatchJobRow;
import detector.admin.application.view.BatchState;
import detector.admin.application.view.JobKind;
import detector.admin.application.view.NewRunForm;
import detector.admin.application.view.Precondition;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.RunStep;
import detector.admin.application.view.StepCode;
import detector.admin.application.view.StepState;
import detector.admin.persistence.DbFixtures;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Start, stan, joby i anulowanie uruchomienia na bazie (R05, część A; etap IV, podrozdz. 7.6). */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
@Transactional
class RunAdapterTest {

    @Autowired RunAdapter runs;
    @Autowired JdbcTemplate jdbc;
    @Autowired NamedParameterJdbcTemplate namedJdbc;
    @Autowired TransactionTemplate transactions;
    @Autowired Settings settings;
    @Autowired AuditWriter audit;
    @Autowired CurrentActor actor;
    DbFixtures db;

    @BeforeEach
    void setUp() {
        db = new DbFixtures(jdbc);
    }

    private StartRun command(JobQueue queue) {
        NewRunForm form = runs.newRunForm();
        var template = form.templates().getFirst();
        return new StartRun(form.generators().getFirst().id(), template.id(), template.version(), queue);
    }

    private static Precondition precondition(NewRunForm form, String code) {
        return form.preconditions().stream().filter(p -> p.code().equals(code)).findFirst().orElseThrow();
    }

    // ---------- warunki startu ----------

    @Test
    void emptyDatabaseReportsEveryMissingCondition() {
        NewRunForm form = runs.newRunForm();

        assertThat(form.canStart()).isFalse();
        assertThat(form.preconditions()).extracting(Precondition::code)
                .containsExactly("SAMPLES", "NO_ACTIVE_RUN", "TEST_SET", "GENERATOR", "TEMPLATE");
        assertThat(precondition(form, "SAMPLES").met()).isFalse();
        assertThat(precondition(form, "SAMPLES").detail()).isEqualTo("0 / 50");
        assertThat(precondition(form, "NO_ACTIVE_RUN").met()).isTrue();
        assertThat(precondition(form, "TEST_SET").detail()).isEqualTo("brak dla schematu cech v2");
        assertThat(precondition(form, "GENERATOR").met()).isFalse();
        assertThat(precondition(form, "TEMPLATE").met()).isFalse();
        assertThat(form.samplesToUse()).isZero();
        assertThat(form.chunkSize()).isEqualTo(25);
        assertThat(form.estimate()).isEqualTo("brak nowych próbek");
    }

    @Test
    void retiredOrUnfrozenTestSetDoesNotCount() {
        db.testSnapshot("test-nie-zamrozony", false, false);
        db.testSnapshot("test-wycofany", true, true);
        assertThat(precondition(runs.newRunForm(), "TEST_SET").met()).isFalse();

        db.testSnapshot("test-2026-11", true, false);
        assertThat(precondition(runs.newRunForm(), "TEST_SET").detail()).isEqualTo("test-2026-11");
    }

    @Test
    void formListsOnlyActiveGeneratorsAndTemplatesWithParams() {
        RunAdapterContractTest.startableState(jdbc, db);
        short inactive = db.generator();
        jdbc.update("UPDATE ml.llm_catalog SET active = false WHERE id = ?", inactive);
        jdbc.update("""
                INSERT INTO ml.prompt_template (name, version, mode, template_text, params)
                VALUES ('kontynuacja', 2, 'continuation', 'Kontynuuj: {tekst}',
                        '{"temperature": 0.8, "top_p": 0.95, "max_new_tokens": 900}')""");

        NewRunForm form = runs.newRunForm();

        assertThat(form.canStart()).isTrue();
        assertThat(form.generators()).noneMatch(g -> g.id() == inactive).allMatch(g -> g.active());
        assertThat(form.templates()).anySatisfy(t -> {
            assertThat(t.id()).isEqualTo("kontynuacja");
            assertThat(t.version()).isEqualTo(2);
            assertThat(t.label()).isEqualTo("kontynuacja v2");
            assertThat(t.paramsSummary()).isEqualTo("temperatura 0,8; top-p 0,95; do 900 tokenów");
        });
    }

    @Test
    void startWithUnmetConditionIsInvalidState() {
        RunAdapterContractTest.startableState(jdbc, db);
        StartRun command = command(JobQueue.SPOT);
        jdbc.update("UPDATE ml.dataset_snapshot SET retired_at = now() WHERE name = 'test-kontrakt'");

        assertThatThrownBy(() -> runs.start(command, UUID.randomUUID()))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.code()).isEqualTo(ConflictException.INVALID_STATE))
                .hasMessageContaining("Zamrożony zbiór testowy");
    }

    @Test
    void inactiveTemplateVersionIsNotFound() {
        RunAdapterContractTest.startableState(jdbc, db);
        StartRun command = command(JobQueue.SPOT);
        jdbc.update("UPDATE ml.prompt_template SET active = false WHERE name = ?", command.templateId());

        assertThatThrownBy(() -> runs.start(command, UUID.randomUUID()))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.violations().getFirst().code())
                        .isEqualTo("NOT_FOUND"));
    }

    // ---------- start ----------

    @Test
    void startFreezesNewSamplesRecordsChampionAndCreatesPendingSteps() {
        RunAdapterContractTest.startableState(jdbc, db);
        long reserve = db.humanSample();
        jdbc.update("UPDATE core.sample SET split_bucket = 12 WHERE id = ?", reserve);
        long pending = db.humanSample();
        jdbc.update("UPDATE core.sample SET status = 'pending' WHERE id = ?", pending);
        long ai = db.aiSample(reserve);
        long champion = db.model("v1.1", "champion");

        long id = runs.start(command(JobQueue.ONDEMAND), UUID.randomUUID());

        var run = jdbc.queryForMap("SELECT * FROM ml.pipeline_run WHERE id = ?", id);
        assertThat(run.get("status")).isEqualTo("QUEUED");
        assertThat(run.get("version")).isEqualTo(1L);
        assertThat(run.get("queue")).isEqualTo("ondemand");
        assertThat(run.get("champion_model_id_at_start")).isEqualTo(champion);
        var input = jdbc.queryForList("SELECT sample_id FROM ml.pipeline_run_input WHERE run_id = ? AND included",
                Long.class, id);
        assertThat(input).hasSize(2).doesNotContain(reserve, pending, ai);
        assertThat(jdbc.queryForList("SELECT step_code FROM ml.pipeline_step WHERE run_id = ? AND state = 'PENDING'",
                String.class, id)).containsExactlyInAnyOrder("VALIDATE", "GENERATE", "EXTRACT", "TRAIN", "EVALUATE",
                "DECIDE");
        assertThat(jdbc.queryForObject("""
                SELECT details->>'samples' FROM core.audit_log WHERE action = 'RUN_STARTED' AND target_id = ?""",
                String.class, String.valueOf(id))).isEqualTo("2");
    }

    @Test
    void runWithoutChampionStartsWithEmptyChampion() {
        RunAdapterContractTest.startableState(jdbc, db);

        long id = runs.start(command(JobQueue.SPOT), UUID.randomUUID());

        assertThat(jdbc.queryForObject("SELECT champion_model_id_at_start FROM ml.pipeline_run WHERE id = ?",
                Long.class, id)).isNull();
    }

    // ---------- stan ----------

    @Test
    void statusDescribesTheRunAndItsSteps() {
        RunAdapterContractTest.startableState(jdbc, db);
        StartRun command = command(JobQueue.ONDEMAND);
        long id = runs.start(command, UUID.randomUUID());

        var view = runs.status(id, 0).orElseThrow();

        assertThat(view.status()).isEqualTo(RunStatus.QUEUED);
        assertThat(view.version()).isEqualTo(1);
        assertThat(view.generator()).startsWith("bielik v").endsWith(" Q4_K_M");
        assertThat(view.mode()).isEqualTo("continuation");
        assertThat(view.templateVersion()).isEqualTo(command.templateId() + " v1");
        assertThat(view.queue()).isEqualTo("ondemand");
        assertThat(view.createdBy()).isEqualTo("system");
        assertThat(view.failure()).isEmpty();
        assertThat(view.steps()).extracting(RunStep::code).containsExactly(StepCode.VALIDATE, StepCode.GENERATE,
                StepCode.EXTRACT, StepCode.TRAIN, StepCode.EVALUATE, StepCode.DECIDE);
        assertThat(view.steps()).allMatch(s -> s.state() == StepState.PENDING && s.label() != null);
        assertThat(runs.status(id, 1)).isEmpty();
    }

    @Test
    void failedRunShowsCodeAndMessage() {
        long id = db.run("FAILED");
        jdbc.update("UPDATE ml.pipeline_run SET failure_message = 'limit etapu VALIDATE', version = 3 WHERE id = ?",
                id);

        var view = runs.status(id, 0).orElseThrow();

        assertThat(view.terminal()).isTrue();
        assertThat(view.failure()).contains("TIMEOUT: limit etapu VALIDATE");
    }

    // ---------- joby ----------

    private void job(String id, long run, String kind, String state, String parent, Integer chunk, Integer arraySize,
                     String updatedAgo) {
        jdbc.update("""
                INSERT INTO ml.pipeline_job (aws_job_id, run_id, step_code, kind, queue, state, parent_job_id,
                                             chunk_index, array_size, updated_at)
                VALUES (?, ?, ?, ?, 'spot', ?, ?, ?, ?, now() - CAST(? AS interval))""",
                id, run, kind, kind, state, parent, chunk, arraySize, updatedAgo);
    }

    @Test
    void jobsListChunksWithTotalsAndFlagRunnableTooLong() {
        long run = db.run("GENERATING");
        job("gen", run, "GENERATE", "RUNNING", null, null, 3, "1 minute");
        job("gen:0", run, "GENERATE", "SUCCEEDED", "gen", 0, null, "1 minute");
        job("gen:1", run, "GENERATE", "RUNNABLE", "gen", 1, null, "20 minutes");
        job("gen:2", run, "GENERATE", "RUNNABLE", "gen", 2, null, "1 minute");
        job("val", run, "VALIDATE", "SUCCEEDED", null, null, null, "30 minutes");

        var all = runs.jobs(JobFilter.ofRun(run));

        assertThat(all).extracting(BatchJobRow::awsJobId).containsExactlyInAnyOrder("gen:0", "gen:1", "gen:2", "val");
        var stuck = all.stream().filter(j -> j.awsJobId().equals("gen:1")).findFirst().orElseThrow();
        assertThat(stuck.chunkIndex()).isEqualTo(1);
        assertThat(stuck.chunkTotal()).isEqualTo(3);
        assertThat(stuck.runnableTooLong()).isTrue();
        assertThat(all).filteredOn(j -> !j.awsJobId().equals("gen:1")).noneMatch(BatchJobRow::runnableTooLong);
        assertThat(runs.jobs(new JobFilter(run, JobKind.GENERATE, BatchState.RUNNABLE)))
                .extracting(BatchJobRow::awsJobId).containsExactlyInAnyOrder("gen:1", "gen:2");
        assertThat(runs.jobs(new JobFilter(null, JobKind.VALIDATE, null))).extracting(BatchJobRow::awsJobId)
                .contains("val").doesNotContain("gen:0");
    }

    // ---------- anulowanie i ponowienie ----------

    @Test
    void cancelSkipsOpenStepsAndTerminatesActiveTopLevelJobs() {
        RunAdapterContractTest.startableState(jdbc, db);
        long id = runs.start(command(JobQueue.SPOT), UUID.randomUUID());
        jdbc.update("UPDATE ml.pipeline_run SET status = 'GENERATING', version = version + 1 WHERE id = ?", id);
        jdbc.update("UPDATE ml.pipeline_step SET state = 'DONE' WHERE run_id = ? AND step_code = 'VALIDATE'", id);
        jdbc.update("UPDATE ml.pipeline_step SET state = 'RUNNING' WHERE run_id = ? AND step_code = 'GENERATE'", id);
        job("val", id, "VALIDATE", "SUCCEEDED", null, null, null, "1 hour");
        job("gen", id, "GENERATE", "RUNNING", null, null, 2, "1 minute");
        job("gen:0", id, "GENERATE", "RUNNING", "gen", 0, null, "1 minute");
        job("gen-retry", id, "GENERATE", "RUNNABLE", null, null, null, "1 minute");
        var batch = new RecordingBatch("gen");

        new RunAdapter(namedJdbc, transactions, settings, audit, actor, batch).cancel(id);

        var view = runs.status(id, 0).orElseThrow();
        assertThat(view.status()).isEqualTo(RunStatus.CANCELLED);
        assertThat(view.version()).isEqualTo(3);
        assertThat(view.steps()).extracting(RunStep::state).containsExactly(StepState.DONE, StepState.SKIPPED,
                StepState.SKIPPED, StepState.SKIPPED, StepState.SKIPPED, StepState.SKIPPED);
        assertThat(batch.terminated).containsExactly("gen", "gen-retry");
        assertThat(jdbc.queryForObject("""
                SELECT details->>'jobs_terminated' FROM core.audit_log WHERE action = 'RUN_CANCELLED' AND target_id = ?""",
                String.class, String.valueOf(id))).isEqualTo("2");
    }

    @Test
    void promotingRunCannotBeCancelled() {
        long id = db.run("PROMOTING");

        assertThatThrownBy(() -> runs.cancel(id)).isInstanceOfSatisfying(ConflictException.class,
                e -> assertThat(e.code()).isEqualTo(ConflictException.INVALID_STATE));
    }

    @Test
    void retryNeedsFailedGenerateChunksWhileGenerating() {
        long id = db.run("GENERATING");
        job("gen", id, "GENERATE", "RUNNING", null, null, 2, "1 minute");
        job("gen:0", id, "GENERATE", "SUCCEEDED", "gen", 0, null, "1 minute");

        assertThatThrownBy(() -> runs.retryFailedChunks(id)).isInstanceOfSatisfying(ConflictException.class,
                e -> assertThat(e.code()).isEqualTo(ConflictException.INVALID_STATE));
    }

    /** Zapisuje przerwane joby; przerwanie {@code failing} kończy się błędem AWS, który anulowanie ma przetrwać. */
    static final class RecordingBatch implements BatchJobPort {
        final List<String> terminated = new ArrayList<>();
        private final String failing;

        RecordingBatch(String failing) {
            this.failing = failing;
        }

        @Override
        public String submit(BatchJobRequest request) {
            throw new UnsupportedOperationException("anulowanie niczego nie zleca");
        }

        @Override
        public void terminate(String jobId, String reason) {
            terminated.add(jobId);
            if (jobId.equals(failing)) {
                throw new ExternalServiceException("Batch niedostępny");
            }
        }
    }

    // ---------- szacunek i parametry ----------

    @Test
    void estimateFollowsTheRunBudget() {
        assertThat(RunAdapter.estimate(300, 25)).isEqualTo("ok. 3 h 30 min (porcje GENERATE: 12, do 4 równolegle)");
        assertThat(RunAdapter.estimate(10, 25)).isEqualTo("ok. 1 h 20 min (porcje GENERATE: 1, do 4 równolegle)");
        assertThat(RunAdapter.estimate(100, 25)).isEqualTo("ok. 1 h 50 min (porcje GENERATE: 4, do 4 równolegle)");
        assertThat(RunAdapter.estimate(0, 25)).isEqualTo("brak nowych próbek");
    }

    @Test
    void paramsSummarySkipsMissingKeys() {
        assertThat(RunAdapter.paramsSummary("{}")).isEmpty();
        assertThat(RunAdapter.paramsSummary(null)).isEmpty();
        assertThat(RunAdapter.paramsSummary("{\"top_p\": 0.9}")).isEqualTo("top-p 0,9");
    }
}
