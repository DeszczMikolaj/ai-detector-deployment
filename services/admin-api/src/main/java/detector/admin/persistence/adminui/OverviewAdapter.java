package detector.admin.persistence.adminui;

import detector.admin.application.champion.ChampionAliasReconciler;
import detector.admin.application.champion.ChampionSync;
import detector.admin.application.port.OverviewPort;
import detector.admin.application.view.ActiveRunSummary;
import detector.admin.application.view.AlertItem;
import detector.admin.application.view.ChampionCard;
import detector.admin.application.view.OverviewView;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.SamplesProgress;
import detector.admin.application.view.Severity;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link OverviewPort} na bazie (WF-A-11, tab. 30). Przegląd odpytywany co 10 s składa się z kilku zapytań
 * agregujących, więc liczymy go zawsze, a wersją stanu jest skrót jego treści (ustalenie z P. Stangretem): dowolna
 * zmiana danych zmienia wersję, a wersja nie zależy od żadnego licznika w bazie.
 *
 * <p>Tygodnie dryfu są puste w prototypie (kontrakt portu P03); agregaty {@code obs.drift_weekly_summary} pokaże
 * widok monitoringu, gdy powstanie.
 */
@Component
@Profile("!fake")
public class OverviewAdapter implements OverviewPort {

    static final int RECENT_AUDIT = 10;

    /** Etykiety etapów jak w atrapie P03 ({@code FakeRunPort.LABELS}). */
    static final Map<String, String> STEP_LABELS = Map.of("VALIDATE", "Walidacja próbek", "GENERATE",
            "Generacja próbek AI", "EXTRACT", "Ekstrakcja cech", "TRAIN", "Trening", "EVALUATE", "Ewaluacja",
            "DECIDE", "Decyzja administratora");

    private final NamedParameterJdbcTemplate jdbc;
    private final Settings settings;
    private final AuditAdapter audit;
    private final ObjectProvider<ChampionAliasReconciler> reconciler;

    public OverviewAdapter(NamedParameterJdbcTemplate jdbc, Settings settings, AuditAdapter audit,
                           ObjectProvider<ChampionAliasReconciler> reconciler) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.audit = audit;
        this.reconciler = reconciler;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OverviewView> overview(long sinceVersion) {
        OverviewView view = build();
        return view.version() == sinceVersion ? Optional.empty() : Optional.of(view);
    }

    private OverviewView build() {
        List<AlertItem> alerts = new ArrayList<>();
        Optional<ChampionCard> champion = champion(alerts);
        SamplesProgress samples = samples(alerts);
        Optional<ActiveRunSummary> run = activeRun(alerts);
        aliasAlert().ifPresent(alerts::add);
        OverviewView content = new OverviewView(0, champion, samples, run, Optional.empty(), Optional.empty(), alerts,
                audit.recent(RECENT_AUDIT));
        return new OverviewView(version(content), champion, samples, run, Optional.empty(), Optional.empty(), alerts,
                content.recent());
    }

    /** Niezerowy, dodatni skrót treści widoku (bez pola version), stabilny między restartami aplikacji. */
    static long version(OverviewView content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(content.toString().getBytes(StandardCharsets.UTF_8));
            long value = ByteBuffer.wrap(digest).getLong() & Long.MAX_VALUE;
            return value == 0 ? 1 : value;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 jest wymagany w każdej implementacji JDK", e);
        }
    }

    // ---------- champion ----------

    private Optional<ChampionCard> champion(List<AlertItem> alerts) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT r.id, r.model_version, r.spacy_model, fs.version AS feature_schema,
                       (SELECT max(p.finished_at) FROM ml.model_promotion p
                        WHERE p.to_model_id = r.id AND p.status = 'DONE') AS promoted_at,
                       (SELECT d.name FROM ml.evaluation_report e JOIN ml.dataset_snapshot d ON d.id = e.test_snapshot_id
                        WHERE e.challenger_model_id = r.id ORDER BY e.created_at DESC LIMIT 1) AS test_set
                FROM ml.model_registry r JOIN core.feature_schema fs ON fs.id = r.feature_schema_id
                WHERE r.status = 'champion'""", Map.of());
        if (rows.isEmpty()) {
            alerts.add(new AlertItem(Severity.WARNING, "NO_CHAMPION", "Rejestr modeli nie ma championa", null,
                    "/admin/models"));
            return Optional.empty();
        }
        Map<String, Object> r = rows.getFirst();
        String version = (String) r.get("model_version");
        Map<String, Double> metrics = new HashMap<>();
        jdbc.query("""
                SELECT m.metric_name, m.value FROM ml.evaluation_metric m
                JOIN ml.evaluation_report e ON e.id = m.report_id
                WHERE m.model_id = :model AND m.slice_type = 'ALL'
                  AND m.metric_name IN ('roc_auc', 'fpr_at_ai_min', 'ai_min')
                  AND e.id = (SELECT id FROM ml.evaluation_report WHERE challenger_model_id = :model
                              ORDER BY created_at DESC LIMIT 1)""", Map.of("model", r.get("id")),
                rs -> {
                    metrics.put(rs.getString(1), rs.getDouble(2));
                });
        Object promotedAt = r.get("promoted_at");
        if (promotedAt == null || r.get("test_set") == null || metrics.size() < 3) {
            // Champion bez raportu ewaluacji (np. przed importem raportu v1.1): karta nie ma czego pokazać.
            alerts.add(new AlertItem(Severity.WARNING, "CHAMPION_REPORT_MISSING",
                    "Champion " + version + " nie ma raportu ewaluacji albo daty promocji", null, "/admin/models/" + version));
            return Optional.empty();
        }
        return Optional.of(new ChampionCard(version, toOffset(promotedAt), metrics.get("roc_auc"),
                metrics.get("fpr_at_ai_min"), metrics.get("ai_min"), (String) r.get("test_set"),
                (String) r.get("feature_schema"), (String) r.get("spacy_model")));
    }

    // ---------- próbki ----------

    private SamplesProgress samples(List<AlertItem> alerts) {
        // Nowa próbka (próg N): zweryfikowana ludzka, spoza snapshotu treningowego zakończonego treningu i spoza
        // rezerwy testowej — zapytanie z etapu IV (podrozdz. 7.8, pod tab. 30).
        Integer validatedUnused = jdbc.queryForObject("""
                SELECT count(*) FROM core.sample s
                WHERE s.label = 'human' AND s.status = 'validated'
                  AND NOT EXISTS (SELECT 1 FROM ml.dataset_snapshot_member m
                                  JOIN ml.model_registry r ON r.train_snapshot_id = m.snapshot_id
                                  WHERE m.sample_id = s.id)
                  AND s.split_bucket NOT BETWEEN 10 AND 14""", Map.of(), Integer.class);
        Map<String, Object> pending = jdbc.queryForMap(
                "SELECT count(*) AS n, min(created_at) AS since FROM core.sample WHERE status = 'pending'", Map.of());
        int pendingReview = ((Number) pending.get("n")).intValue();
        if (pendingReview > 0) {
            alerts.add(new AlertItem(Severity.INFO, "PENDING_SAMPLES", "Próbki czekające na decyzję: " + pendingReview,
                    toOffset(pending.get("since")), "/admin/samples?status=PENDING"));
        }
        return new SamplesProgress(validatedUnused, settings.integer(Settings.MIN_NEW_SAMPLES), pendingReview);
    }

    // ---------- uruchomienie ----------

    private Optional<ActiveRunSummary> activeRun(List<AlertItem> alerts) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT r.id, r.status, r.current_step, r.queue, r.created_at, s.progress_done, s.progress_total,
                       m.model_version AS challenger
                FROM ml.pipeline_run r
                LEFT JOIN ml.pipeline_step s ON s.run_id = r.id AND s.step_code = r.current_step
                LEFT JOIN ml.model_registry m ON m.id = r.challenger_model_id
                WHERE r.status NOT IN ('PROMOTED', 'REJECTED', 'FAILED', 'CANCELLED')""", Map.of());
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> r = rows.getFirst();
        long runId = ((Number) r.get("id")).longValue();
        RunStatus status = RunStatus.valueOf((String) r.get("status"));
        String step = (String) r.get("current_step");
        if (status == RunStatus.AWAITING_DECISION && r.get("challenger") != null) {
            alerts.add(new AlertItem(Severity.INFO, "AWAITING_DECISION", "Challenger " + r.get("challenger")
                    + " czeka na decyzję", null, "/admin/models/" + r.get("challenger")));
        }
        Map<String, Object> jobs = jdbc.queryForMap("""
                SELECT count(*) FILTER (WHERE state = 'FAILED') AS failed,
                       count(*) FILTER (WHERE state = 'RUNNABLE'
                                        AND updated_at < now() - make_interval(mins => :minutes)) AS stuck,
                       min(updated_at) FILTER (WHERE state = 'RUNNABLE') AS stuck_since
                FROM ml.pipeline_job WHERE run_id = :run""",
                Map.of("run", runId, "minutes", settings.integer(Settings.RUNNABLE_MAX_MINUTES)));
        long failed = ((Number) jobs.get("failed")).longValue();
        long stuck = ((Number) jobs.get("stuck")).longValue();
        if (failed > 0) {
            alerts.add(new AlertItem(Severity.ERROR, "FAILED_CHUNKS", "Nieudane zadania uruchomienia: " + failed, null,
                    "/admin/runs/" + runId + "/jobs"));
        }
        if (stuck > 0) {
            alerts.add(new AlertItem(Severity.WARNING, "RUNNABLE_TOO_LONG", "Zadania czekające na zasoby zbyt długo: "
                    + stuck, toOffset(jobs.get("stuck_since")), "/admin/runs/" + runId + "/jobs"));
        }
        return Optional.of(new ActiveRunSummary(runId, status, step == null ? "W kolejce" : STEP_LABELS.get(step),
                (Integer) r.get("progress_done"), (Integer) r.get("progress_total"), (String) r.get("queue"),
                toOffset(r.get("created_at"))));
    }

    // ---------- alias championa ----------

    private Optional<AlertItem> aliasAlert() {
        ChampionAliasReconciler bean = reconciler.getIfAvailable();
        if (bean == null) {
            return Optional.empty();
        }
        ChampionSync sync = bean.lastResult();
        if (sync.status() != ChampionSync.Status.OUT_OF_SYNC) {
            return Optional.empty();
        }
        return Optional.of(new AlertItem(Severity.ERROR, "ALIAS_MISMATCH", sync.detail(),
                sync.checkedAt() == null ? null : sync.checkedAt().atOffset(ZoneOffset.UTC), "/admin/models"));
    }

    private static OffsetDateTime toOffset(Object value) {
        return switch (value) {
            case null -> null;
            case OffsetDateTime odt -> odt;
            case java.sql.Timestamp ts -> ts.toInstant().atOffset(ZoneOffset.UTC);
            case java.time.Instant instant -> instant.atOffset(ZoneOffset.UTC);
            default -> throw new IllegalStateException("nieoczekiwany typ czasu: " + value.getClass());
        };
    }
}
