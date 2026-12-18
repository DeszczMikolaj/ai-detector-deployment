package detector.admin.persistence.adminui;

import detector.admin.application.audit.CurrentActor;
import detector.admin.application.pipeline.RunStateMachine;
import detector.admin.application.port.BatchJobPort;
import detector.admin.application.port.ConflictException;
import detector.admin.application.port.JobFilter;
import detector.admin.application.port.JobQueue;
import detector.admin.application.port.NotFoundException;
import detector.admin.application.port.RunPort;
import detector.admin.application.port.StartRun;
import detector.admin.application.port.ValidationException;
import detector.admin.application.view.BatchJobRow;
import detector.admin.application.view.BatchState;
import detector.admin.application.view.JobKind;
import detector.admin.application.view.LlmCatalogEntry;
import detector.admin.application.view.NewRunForm;
import detector.admin.application.view.Precondition;
import detector.admin.application.view.PromptTemplateOption;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.RunStatusView;
import detector.admin.application.view.RunStep;
import detector.admin.application.view.StepCode;
import detector.admin.application.view.StepState;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link RunPort} na bazie (R05, część A): formularz z warunkami startu, idempotentny start, stan z wersją do pollingu,
 * lista jobów i anulowanie (etap IV, podrozdz. 7.6, UC-A5, UC-A6, WF-P-01, 03, 09).
 *
 * <p>Start to jedna transakcja: uruchomienie {@code QUEUED} z wersją 1, champion zapisany przy starcie (P6), wejście
 * zamrożone w {@code ml.pipeline_run_input} (P4), sześć kroków {@code PENDING} i wpis w audycie. Najwyżej jedno
 * aktywne uruchomienie (P5) i niepowtarzalność klucza idempotencji pilnują unikalne indeksy V5, więc równoległe starty
 * nie potrzebują blokad: przegrany dostaje ten sam identyfikator albo {@code RUN_ACTIVE}.
 *
 * <p>Każda zmiana stanu uruchomienia zwiększa {@code ml.pipeline_run.version} w tej samej transakcji, a panel odpytuje
 * stan z ostatnią znaną wersją (rys. 9). Eksport wejścia i zlecanie etapów w AWS Batch należą do modułu pipeline
 * (R05, część B).
 */
@Component
@Profile("!fake")
public class RunAdapter implements RunPort {

    private static final Logger log = LoggerFactory.getLogger(RunAdapter.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Kroki w kolejności widoku (rys. 20). */
    static final List<StepCode> STEPS = List.of(StepCode.VALIDATE, StepCode.GENERATE, StepCode.EXTRACT,
            StepCode.TRAIN, StepCode.EVALUATE, StepCode.DECIDE);
    private static final String STEP_ORDER = "array_position(ARRAY['VALIDATE', 'GENERATE', 'EXTRACT', 'TRAIN', "
            + "'EVALUATE', 'DECIDE'], s.step_code)";
    private static final String ACTIVE = "status NOT IN ('PROMOTED', 'REJECTED', 'FAILED', 'CANCELLED')";

    // Szacunek czasu z budżetu uruchomienia (etap IV, podrozdz. 7.6, WN-08; do zmierzenia w PO-05): ok. 2 min generacji
    // na próbkę (ADR-0010), 4 równoległe workery GENERATE, pozostałe etapy razem poniżej godziny.
    static final int MINUTES_PER_SAMPLE = 2;
    static final int PARALLEL_WORKERS = 4;
    static final int OTHER_STEPS_MINUTES = 60;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Settings settings;
    private final AuditWriter audit;
    private final CurrentActor actor;
    private final BatchJobPort batch;

    public RunAdapter(NamedParameterJdbcTemplate jdbc, TransactionTemplate tx, Settings settings, AuditWriter audit,
                      CurrentActor actor, BatchJobPort batch) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.settings = settings;
        this.audit = audit;
        this.actor = actor;
        this.batch = batch;
    }

    // ---------- formularz i warunki startu ----------

    /** Stan potrzebny do warunków startu (etap IV, podrozdz. 7.6, rekord {@code Precondition}). */
    record StartState(int newSamples, int required, Long activeRunId, String featureSchema, String testSet,
                      int activeGenerators, int activeTemplates) {

        List<Precondition> preconditions() {
            return List.of(
                    new Precondition("SAMPLES", "Co najmniej " + required + " nowych zweryfikowanych próbek ludzkich",
                            newSamples >= required, newSamples + " / " + required),
                    new Precondition("NO_ACTIVE_RUN", "Brak trwającego uruchomienia", activeRunId == null,
                            activeRunId == null ? null : "uruchomienie #" + activeRunId),
                    new Precondition("TEST_SET", "Zamrożony zbiór testowy w bieżącym schemacie cech", testSet != null,
                            testSet != null ? testSet : "brak dla schematu cech v" + featureSchema),
                    new Precondition("GENERATOR", "Aktywny generator w katalogu", activeGenerators > 0,
                            "aktywnych: " + activeGenerators),
                    new Precondition("TEMPLATE", "Aktywny szablon promptu", activeTemplates > 0,
                            "aktywnych: " + activeTemplates));
        }
    }

    @Override
    public NewRunForm newRunForm() {
        return tx.execute(s -> {
            StartState state = startState();
            int chunkSize = settings.integer(Settings.GENERATE_CHUNK_SIZE);
            return new NewRunForm(state.preconditions(), generators(), templates(), state.newSamples(), chunkSize,
                    estimate(state.newSamples(), chunkSize), UUID.randomUUID().toString());
        });
    }

    StartState startState() {
        Map<String, Object> schema = jdbc.queryForMap(
                "SELECT id, version FROM core.feature_schema ORDER BY version::int DESC LIMIT 1", Map.of());
        List<String> testSets = jdbc.queryForList("""
                SELECT name FROM ml.dataset_snapshot
                WHERE purpose = 'test' AND frozen_at IS NOT NULL AND retired_at IS NULL AND feature_schema_id = :schema
                ORDER BY frozen_at DESC LIMIT 1""", Map.of("schema", schema.get("id")), String.class);
        List<Long> active = jdbc.queryForList("SELECT id FROM ml.pipeline_run WHERE " + ACTIVE, Map.of(), Long.class);
        Map<String, Object> counts = jdbc.queryForMap("""
                SELECT (SELECT count(*) FROM core.sample s WHERE %s) AS new_samples,
                       (SELECT count(*) FROM ml.llm_catalog WHERE active) AS generators,
                       (SELECT count(*) FROM ml.prompt_template WHERE active) AS templates""".formatted(
                NewSamples.CONDITION), Map.of());
        return new StartState(((Number) counts.get("new_samples")).intValue(), settings.integer(Settings.MIN_NEW_SAMPLES),
                active.isEmpty() ? null : active.getFirst(), (String) schema.get("version"),
                testSets.isEmpty() ? null : testSets.getFirst(), ((Number) counts.get("generators")).intValue(),
                ((Number) counts.get("templates")).intValue());
    }

    private List<LlmCatalogEntry> generators() {
        return jdbc.query("""
                SELECT g.id, g.family, g.version, g.quantization, g.size_bytes, g.sha256, g.license, g.hf_revision,
                       g.active, (SELECT count(*) FROM core.sample_lineage l WHERE l.generator_id = g.id) AS generated
                FROM ml.llm_catalog g WHERE g.active ORDER BY g.family, g.version, g.quantization""",
                (rs, i) -> new LlmCatalogEntry(rs.getLong("id"), rs.getString("family"), rs.getString("version"),
                        rs.getString("quantization"), rs.getLong("size_bytes"), rs.getString("sha256"),
                        rs.getString("license"), rs.getString("hf_revision"), rs.getBoolean("active"),
                        rs.getLong("generated")));
    }

    private List<PromptTemplateOption> templates() {
        return jdbc.query("""
                SELECT name, version, mode, params::text AS params FROM ml.prompt_template
                WHERE active ORDER BY name, version DESC""",
                (rs, i) -> new PromptTemplateOption(rs.getString("name"), rs.getInt("version"), rs.getString("mode"),
                        rs.getString("name") + " v" + rs.getInt("version"), paramsSummary(rs.getString("params"))));
    }

    /** Parametry szablonu do wyświetlenia, np. „temperatura 0,8; top-p 0,95; do 900 tokenów”. */
    static String paramsSummary(String params) {
        JsonNode node = JSON.readTree(params == null ? "{}" : params);
        List<String> parts = new ArrayList<>();
        if (node.hasNonNull("temperature")) {
            parts.add("temperatura " + decimal(node.get("temperature")));
        }
        if (node.hasNonNull("top_p")) {
            parts.add("top-p " + decimal(node.get("top_p")));
        }
        if (node.hasNonNull("max_new_tokens")) {
            parts.add("do " + node.get("max_new_tokens").asInt() + " tokenów");
        }
        return String.join("; ", parts);
    }

    private static String decimal(JsonNode value) {
        return value.asString().replace('.', ',');
    }

    /** Szacunek czasu uruchomienia: fale porcji GENERATE i stały czas pozostałych etapów. */
    static String estimate(int samples, int chunkSize) {
        if (samples <= 0) {
            return "brak nowych próbek";
        }
        int chunks = Math.ceilDiv(samples, chunkSize);
        int waves = Math.ceilDiv(chunks, PARALLEL_WORKERS);
        int minutes = waves * Math.min(samples, chunkSize) * MINUTES_PER_SAMPLE + OTHER_STEPS_MINUTES;
        String time = minutes % 60 == 0 ? minutes / 60 + " h" : minutes / 60 + " h " + minutes % 60 + " min";
        return "ok. " + time + " (porcje GENERATE: " + chunks + ", do " + PARALLEL_WORKERS + " równolegle)";
    }

    // ---------- start ----------

    @Override
    public long start(StartRun command, UUID idempotencyKey) {
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        try {
            return tx.execute(s -> startInTransaction(command, idempotencyKey));
        } catch (DuplicateKeyException e) {
            // Równoległy start przegrał na unikalnym indeksie: ten sam klucz (powtórzone żądanie) albo inne aktywne
            // uruchomienie (P5).
            return tx.execute(s -> replay(command, idempotencyKey).orElseThrow(() -> new ConflictException(
                    ConflictException.RUN_ACTIVE, "Trwa inne uruchomienie douczania")));
        }
    }

    private long startInTransaction(StartRun command, UUID key) {
        Optional<Long> replayed = replay(command, key);
        if (replayed.isPresent()) {
            return replayed.get();
        }
        List<Short> generator = jdbc.queryForList("SELECT id FROM ml.llm_catalog WHERE id = :id AND active",
                Map.of("id", command.generatorId()), Short.class);
        if (generator.isEmpty()) {
            throw ValidationException.of("generatorId", "NOT_FOUND");
        }
        List<Long> template = jdbc.queryForList("""
                SELECT id FROM ml.prompt_template WHERE name = :name AND version = :version AND active""",
                Map.of("name", command.templateId(), "version", command.templateVersion()), Long.class);
        if (template.isEmpty()) {
            throw ValidationException.of("templateId", "NOT_FOUND");
        }
        StartState state = startState();
        if (state.activeRunId() != null) {
            throw new ConflictException(ConflictException.RUN_ACTIVE, "Trwa uruchomienie #" + state.activeRunId());
        }
        String unmet = state.preconditions().stream().filter(p -> !p.met()).map(Precondition::label)
                .collect(Collectors.joining("; "));
        if (!unmet.isEmpty()) {
            throw new ConflictException(ConflictException.INVALID_STATE, "Warunki startu nie są spełnione: " + unmet);
        }

        long runId = jdbc.queryForObject("""
                INSERT INTO ml.pipeline_run (status, version, queue, generator_id, prompt_template_id,
                                             champion_model_id_at_start, idempotency_key, created_by)
                VALUES ('QUEUED', 1, :queue, :generator, :template,
                        (SELECT id FROM ml.model_registry WHERE status = 'champion'), :key, :actor)
                RETURNING id""", new MapSqlParameterSource()
                .addValue("queue", queue(command.queue()))
                .addValue("generator", generator.getFirst())
                .addValue("template", template.getFirst())
                .addValue("key", key)
                .addValue("actor", actor.userId().orElse(null)), Long.class);
        int samples = jdbc.update("INSERT INTO ml.pipeline_run_input (run_id, sample_id) SELECT :run, s.id "
                + "FROM core.sample s WHERE " + NewSamples.CONDITION, Map.of("run", runId));
        jdbc.update("INSERT INTO ml.pipeline_step (run_id, step_code) SELECT :run, unnest(CAST(:steps AS text[]))",
                new MapSqlParameterSource().addValue("run", runId)
                        .addValue("steps", STEPS.stream().map(StepCode::name).toArray(String[]::new)));
        audit.write(AuditWriter.RUN_STARTED, "run", runId, Map.of("queue", queue(command.queue()),
                "generator_id", generator.getFirst(), "template", command.templateId() + " v"
                        + command.templateVersion(), "samples", samples));
        log.atInfo().addKeyValue("event", "run_started").addKeyValue("run_id", runId)
                .addKeyValue("queue", queue(command.queue())).addKeyValue("samples", samples)
                .log("Uruchomienie douczania #{} w kolejce", runId);
        return runId;
    }

    /**
     * Uruchomienie z tym samym kluczem idempotencji: jego identyfikator, gdy dane się zgadzają.
     *
     * @throws ConflictException klucz użyty z innymi danymi ({@link ConflictException#IDEMPOTENCY_KEY_REUSED})
     */
    private Optional<Long> replay(StartRun command, UUID key) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT r.id, r.generator_id, r.queue, t.name, t.version
                FROM ml.pipeline_run r JOIN ml.prompt_template t ON t.id = r.prompt_template_id
                WHERE r.idempotency_key = :key""", Map.of("key", key));
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> r = rows.getFirst();
        boolean same = ((Number) r.get("generator_id")).longValue() == command.generatorId()
                && command.templateId().equals(r.get("name"))
                && ((Number) r.get("version")).intValue() == command.templateVersion()
                && queue(command.queue()).equals(r.get("queue"));
        if (!same) {
            throw new ConflictException(ConflictException.IDEMPOTENCY_KEY_REUSED,
                    "Klucz idempotencji użyty już z innymi danymi (uruchomienie #" + r.get("id") + ")");
        }
        return Optional.of(((Number) r.get("id")).longValue());
    }

    private static String queue(JobQueue queue) {
        return queue.name().toLowerCase(Locale.ROOT);
    }

    // ---------- stan ----------

    @Override
    public Optional<RunStatusView> status(long id, long sinceVersion) {
        return tx.execute(s -> {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT r.id, r.version, r.status, r.queue, r.created_at, r.failure_code, r.failure_message,
                           g.family, g.version AS generator_version, g.quantization,
                           t.name AS template_name, t.version AS template_version, t.mode,
                           coalesce(u.username, :system) AS created_by
                    FROM ml.pipeline_run r
                    JOIN ml.llm_catalog g ON g.id = r.generator_id
                    JOIN ml.prompt_template t ON t.id = r.prompt_template_id
                    LEFT JOIN core.app_user u ON u.id = r.created_by
                    WHERE r.id = :id""", Map.of("id", id, "system", CurrentActor.SYSTEM_NAME));
            if (rows.isEmpty()) {
                throw new NotFoundException("run", id);
            }
            Map<String, Object> r = rows.getFirst();
            long version = ((Number) r.get("version")).longValue();
            if (version <= sinceVersion) {
                return Optional.empty();
            }
            RunStatus status = RunStatus.valueOf((String) r.get("status"));
            String failureCode = (String) r.get("failure_code");
            String failureMessage = (String) r.get("failure_message");
            Optional<String> failure = failureCode == null ? Optional.empty()
                    : Optional.of(failureMessage == null ? failureCode : failureCode + ": " + failureMessage);
            return Optional.of(new RunStatusView(id, version, status, status.terminal(), steps(id),
                    r.get("family") + " " + r.get("generator_version") + " " + r.get("quantization"),
                    (String) r.get("mode"), r.get("template_name") + " v" + r.get("template_version"),
                    (String) r.get("queue"), toOffset(r.get("created_at")), (String) r.get("created_by"), failure));
        });
    }

    private List<RunStep> steps(long runId) {
        return jdbc.query("""
                SELECT s.step_code, s.state, s.started_at, s.finished_at, s.progress_done, s.progress_total
                FROM ml.pipeline_step s WHERE s.run_id = :run ORDER BY %s""".formatted(STEP_ORDER),
                Map.of("run", runId), (rs, i) -> {
                    String code = rs.getString("step_code");
                    return new RunStep(StepCode.valueOf(code), OverviewAdapter.STEP_LABELS.get(code),
                            StepState.valueOf(rs.getString("state")), rs.getObject("started_at", OffsetDateTime.class),
                            rs.getObject("finished_at", OffsetDateTime.class), nullableInt(rs, "progress_done"),
                            nullableInt(rs, "progress_total"));
                });
    }

    // ---------- joby ----------

    @Override
    public List<BatchJobRow> jobs(JobFilter filter) {
        // Rodzic zadania tablicowego tylko grupuje porcje, więc lista pokazuje porcje i zwykłe joby.
        List<String> where = new ArrayList<>(List.of("j.array_size IS NULL"));
        var params = new MapSqlParameterSource("minutes", settings.integer(Settings.RUNNABLE_MAX_MINUTES));
        if (filter.runId() != null) {
            where.add("j.run_id = :run");
            params.addValue("run", filter.runId());
        }
        if (filter.kind() != null) {
            where.add("j.kind = :kind");
            params.addValue("kind", filter.kind().name());
        }
        if (filter.state() != null) {
            where.add("j.state = :state");
            params.addValue("state", filter.state().name());
        }
        return jdbc.query("""
                SELECT j.aws_job_id, j.kind, j.queue, j.state, j.attempt, j.chunk_index, p.array_size AS chunk_total,
                       j.created_at, j.started_at, j.stopped_at, j.status_reason,
                       (j.state = 'RUNNABLE' AND j.updated_at < now() - make_interval(mins => :minutes)) AS too_long
                FROM ml.pipeline_job j LEFT JOIN ml.pipeline_job p ON p.aws_job_id = j.parent_job_id
                WHERE %s ORDER BY j.created_at DESC, j.chunk_index""".formatted(String.join(" AND ", where)), params,
                (rs, i) -> new BatchJobRow(rs.getString("aws_job_id"), JobKind.valueOf(rs.getString("kind")),
                        rs.getString("queue"), BatchState.valueOf(rs.getString("state")), rs.getInt("attempt"),
                        nullableInt(rs, "chunk_index"), nullableInt(rs, "chunk_total"),
                        rs.getObject("created_at", OffsetDateTime.class),
                        rs.getObject("started_at", OffsetDateTime.class),
                        rs.getObject("stopped_at", OffsetDateTime.class), rs.getString("status_reason"),
                        rs.getBoolean("too_long"), null));
    }

    // ---------- anulowanie i ponowienie ----------

    @Override
    public void cancel(long id) {
        List<String> jobs = tx.execute(s -> {
            RunStatus status = lockStatus(id);
            RunStateMachine.requireAllowed(id, status, RunStatus.CANCELLED);
            jdbc.update("""
                    UPDATE ml.pipeline_run SET status = 'CANCELLED', finished_at = now(), version = version + 1
                    WHERE id = :id""", Map.of("id", id));
            jdbc.update("UPDATE ml.pipeline_step SET state = 'SKIPPED' WHERE run_id = :id AND state IN ('PENDING', "
                    + "'RUNNING')", Map.of("id", id));
            List<String> active = jdbc.queryForList("""
                    SELECT aws_job_id FROM ml.pipeline_job
                    WHERE run_id = :id AND parent_job_id IS NULL AND state NOT IN ('SUCCEEDED', 'FAILED')
                    ORDER BY created_at""", Map.of("id", id), String.class);
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("from", status.name());
            details.put("jobs_terminated", active.size());
            audit.write(AuditWriter.RUN_CANCELLED, "run", id, details);
            return active;
        });
        // TerminateJob po zatwierdzeniu: stan CANCELLED jest od razu widoczny w panelu (WF-P-09, do 5 s), a zdarzenia
        // przerwanych jobów po stanie końcowym tylko się zapisują (rys. 20). Przerwanie rodzica tablicy przerywa porcje.
        for (String job : jobs) {
            try {
                batch.terminate(job, "Anulowane przez administratora (uruchomienie #" + id + ")");
            } catch (RuntimeException e) {
                log.atWarn().addKeyValue("event", "run_job_terminate_failed").addKeyValue("run_id", id)
                        .addKeyValue("aws_job_id", job).setCause(e)
                        .log("Nie przerwano joba {} anulowanego uruchomienia #{}", job, id);
            }
        }
    }

    @Override
    public void retryFailedChunks(long id) {
        tx.executeWithoutResult(s -> {
            RunStatus status = lockStatus(id);
            Integer failed = jdbc.queryForObject("""
                    SELECT count(*) FROM ml.pipeline_job
                    WHERE run_id = :id AND kind = 'GENERATE' AND array_size IS NULL AND state = 'FAILED'""",
                    Map.of("id", id), Integer.class);
            if (status != RunStatus.GENERATING || failed == null || failed == 0) {
                throw new ConflictException(ConflictException.INVALID_STATE,
                        "Uruchomienie #" + id + " nie ma nieudanych porcji generacji do ponowienia");
            }
            // Ponowienie zleca nowy plik params i zadanie tablicowe (WF-P-08, contracts/pipeline/README.md), a to
            // robi pipeline-io z części B. Bez niego porcje nie mają stanu FAILED, więc tu nie dochodzimy.
            throw new UnsupportedOperationException("Ponowienie porcji wymaga pipeline-io (R05, część B)");
        });
    }

    private RunStatus lockStatus(long id) {
        List<String> status = jdbc.queryForList("SELECT status FROM ml.pipeline_run WHERE id = :id FOR UPDATE",
                Map.of("id", id), String.class);
        if (status.isEmpty()) {
            throw new NotFoundException("run", id);
        }
        return RunStatus.valueOf(status.getFirst());
    }

    // ---------- pomocnicze ----------

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static OffsetDateTime toOffset(Object value) {
        return switch (value) {
            case null -> null;
            case OffsetDateTime odt -> odt;
            case java.sql.Timestamp ts -> ts.toInstant().atOffset(java.time.ZoneOffset.UTC);
            case java.time.Instant instant -> instant.atOffset(java.time.ZoneOffset.UTC);
            default -> throw new IllegalStateException("nieoczekiwany typ czasu: " + value.getClass());
        };
    }
}
