package detector.admin.persistence.adminui;

import detector.admin.application.audit.CurrentActor;
import detector.admin.application.model.PromotionRequested;
import detector.admin.application.port.ConflictException;
import detector.admin.application.port.EvaluationReportPort;
import detector.admin.application.port.EvaluationReportPort.ReportDetails;
import detector.admin.application.port.ModelPort;
import detector.admin.application.port.NotFoundException;
import detector.admin.application.port.ValidationException;
import detector.admin.application.view.Calibration;
import detector.admin.application.view.DatasetSummary;
import detector.admin.application.view.EvaluationReport;
import detector.admin.application.view.GateResult;
import detector.admin.application.view.MetricComparison;
import detector.admin.application.view.ModelDetail;
import detector.admin.application.view.ModelRow;
import detector.admin.application.view.ModelStatus;
import detector.admin.application.view.PromotionKind;
import detector.admin.application.view.PromotionStatus;
import detector.admin.application.view.PromotionStatusView;
import detector.admin.application.view.SliceComparison;
import detector.admin.application.view.SliceType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link ModelPort} na schemacie R02 (P09, A5). Odczyt: rejestr ({@code ml.model_registry}), raport z bazy (bramki z
 * {@code ml.evaluation_report.gates}, metryki i przekroje z {@code ml.evaluation_metric}, zbiory z
 * {@code ml.dataset_snapshot}), procedury z {@code ml.model_promotion}. Polecenia sprawdzają reguły portu w tej samej
 * kolejności co atrapa, zapisują wiersz procedury {@code RUNNING} z kluczem idempotencji i wpis audytu, a wydanie
 * zleca zdarzeniem {@link PromotionRequested} usłudze promocji (R08). Jedną procedurę naraz pilnuje indeks
 * {@code model_promotion_one_running}. Wersje i statusy w bazie małymi literami — mapowanie tutaj.
 *
 * <p>Krzywe kalibracji, macierze pomyłek i ważność cech są tylko w raporcie JSON w S3 ({@code report_s3_uri}); czyta
 * je {@link EvaluationReportPort} (S8). Bez raportu w S3 te sekcje są puste, reszta raportu pochodzi z bazy.
 */
@Component
@Profile("!fake")
@Transactional(readOnly = true)
public class ModelAdapter implements ModelPort {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final String ROWS = """
            WITH champion_since AS (
                SELECT p.to_model_id AS model_id, max(p.finished_at) AS since
                FROM ml.model_promotion p WHERE p.status = 'DONE' GROUP BY p.to_model_id
            ), latest_report AS (
                SELECT DISTINCT ON (e.challenger_model_id) e.id, e.challenger_model_id
                FROM ml.evaluation_report e ORDER BY e.challenger_model_id, e.created_at DESC, e.id DESC
            )
            SELECT r.id, r.model_version, r.status, r.created_at, r.spacy_model, r.pipeline_run_id, r.lambda_version,
                   r.train_snapshot_id, fs.version AS feature_schema, c.since AS champion_from,
                   (SELECT min(p.finished_at) FROM ml.model_promotion p
                    WHERE p.status = 'DONE' AND p.from_model_id = r.id AND c.since IS NOT NULL
                      AND p.finished_at >= c.since) AS champion_to,
                   (SELECT m.value FROM ml.evaluation_metric m WHERE m.report_id = lr.id AND m.model_id = r.id
                      AND m.slice_type = 'ALL' AND m.metric_name = 'roc_auc') AS roc_auc,
                   (SELECT m.value FROM ml.evaluation_metric m WHERE m.report_id = lr.id AND m.model_id = r.id
                      AND m.slice_type = 'ALL' AND m.metric_name = 'fpr_at_ai_min') AS fpr_at_ai_min
            FROM ml.model_registry r
            JOIN core.feature_schema fs ON fs.id = r.feature_schema_id
            LEFT JOIN champion_since c ON c.model_id = r.id
            LEFT JOIN latest_report lr ON lr.challenger_model_id = r.id
            WHERE CAST(:version AS text) IS NULL OR r.model_version = CAST(:version AS text)
            ORDER BY r.created_at DESC, r.id DESC""";

    private final NamedParameterJdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final AuditWriter audit;
    private final CurrentActor actor;
    private final EvaluationReportPort reportSections;

    public ModelAdapter(NamedParameterJdbcTemplate jdbc, ApplicationEventPublisher events, AuditWriter audit,
                        CurrentActor actor, EvaluationReportPort reportSections) {
        this.reportSections = reportSections;
        this.jdbc = jdbc;
        this.events = events;
        this.audit = audit;
        this.actor = actor;
    }

    // ---------- odczyt ----------

    @Override
    public List<ModelRow> list() {
        return rows(null).stream().map(Registered::row).toList();
    }

    @Override
    public ModelDetail detail(String version) {
        Registered model = registered(version);
        Optional<EvaluationReport> report = report(model);
        boolean idle = runningPromotion().isEmpty();
        // Bez championa nie ma źródła promocji (model_promotion_import_has_no_source); pierwszy champion to import.
        boolean promotable = idle && model.row().status() == ModelStatus.CHALLENGER && champion().isPresent()
                && report.map(EvaluationReport::promotable).orElse(false);
        return new ModelDetail(model.row(), report, promotable, idle && rollbackTarget(model));
    }

    @Override
    public PromotionStatusView promotion(long id) {
        return jdbc.query("""
                SELECT p.id, p.kind, f.model_version AS from_version, t.model_version AS to_version, p.status,
                       p.lambda_version, p.error, p.started_at, p.finished_at
                FROM ml.model_promotion p
                LEFT JOIN ml.model_registry f ON f.id = p.from_model_id
                JOIN ml.model_registry t ON t.id = p.to_model_id
                WHERE p.id = :id""", Map.of("id", id), (rs, i) -> {
            var status = PromotionStatus.valueOf(rs.getString("status"));
            return new PromotionStatusView(rs.getLong("id"), kind(rs.getString("kind")), rs.getString("from_version"),
                    rs.getString("to_version"), status, status.terminal(), integer(rs, "lambda_version"),
                    Optional.ofNullable(rs.getString("error")), rs.getObject("started_at", OffsetDateTime.class),
                    Optional.ofNullable(rs.getObject("finished_at", OffsetDateTime.class)));
        }).stream().findFirst().orElseThrow(() -> new NotFoundException("Procedura wydania", id));
    }

    // ---------- polecenia ----------

    @Override
    @Transactional
    public long promote(String version, String expectedChampion, String confirmVersion, UUID idempotencyKey) {
        Optional<Long> replayed = replay(idempotencyKey, PromotionKind.PROMOTE, version);
        if (replayed.isPresent()) {
            return replayed.get();
        }
        lock(version);
        Registered model = registered(version);
        if (!version.equals(confirmVersion)) {
            throw ValidationException.of("confirmVersion", "MISMATCH");
        }
        Optional<Registered> champion = champion();
        String championVersion = champion.map(c -> c.row().version()).orElse(null);
        if (!Objects.equals(championVersion, expectedChampion)) {
            throw new ConflictException(ConflictException.CHAMPION_CHANGED, "Championem jest teraz " + championVersion);
        }
        if (!detail(version).promotable()) {
            throw new ConflictException(ConflictException.INVALID_STATE, "Model " + version + " nie jest promowalny");
        }
        return start(PromotionKind.PROMOTE, champion.orElse(null), model, idempotencyKey);
    }

    @Override
    @Transactional
    public long rollback(String targetVersion, UUID idempotencyKey) {
        Optional<Long> replayed = replay(idempotencyKey, PromotionKind.ROLLBACK, targetVersion);
        if (replayed.isPresent()) {
            return replayed.get();
        }
        Optional<Registered> champion = champion();
        Registered target = registered(targetVersion);
        if (runningPromotion().isPresent() || !rollbackTarget(target)) {
            throw new ConflictException(ConflictException.INVALID_STATE,
                    "Model " + targetVersion + " nie jest celem przywrócenia");
        }
        return start(PromotionKind.ROLLBACK, champion.orElse(null), target, idempotencyKey);
    }

    /**
     * Odrzuca challengera. Schemat nie przechowuje klucza odrzucenia, więc powtórzenie rozpoznajemy po stanie: model
     * już odrzucony z tym samym powodem to sukces bez zmian; inny stan — konflikt.
     */
    @Override
    @Transactional
    public void reject(String version, String reason, UUID idempotencyKey) {
        if (reason == null || reason.isBlank()) {
            throw ValidationException.of("reason", "REQUIRED");
        }
        String text = reason.strip();
        lock(version);
        Registered model = registered(version);
        if (model.row().status() == ModelStatus.REJECTED && text.equals(model.rejectedReason())) {
            return;
        }
        if (model.row().status() != ModelStatus.CHALLENGER) {
            throw new ConflictException(ConflictException.INVALID_STATE, "Model " + version + " nie jest challengerem");
        }
        if (beingReleased(model)) {
            throw new ConflictException(ConflictException.INVALID_STATE, "Trwa procedura wydania modelu " + version);
        }
        jdbc.update("""
                UPDATE ml.model_registry SET status = 'rejected', rejected_at = now(), rejected_reason = :reason
                WHERE id = :id AND status = 'challenger'""", Map.of("id", model.id(), "reason", text));
        audit.write(AuditWriter.MODEL_REJECTED, "model", version, Map.of("reason_chars", text.length()));
    }

    private long start(PromotionKind kind, Registered from, Registered to, UUID key) {
        var params = new MapSqlParameterSource()
                .addValue("kind", kind.name().toLowerCase(Locale.ROOT))
                .addValue("from", from == null ? null : from.id())
                .addValue("to", to.id())
                .addValue("run", kind == PromotionKind.PROMOTE ? to.runId() : null)
                .addValue("key", key)
                .addValue("actor", actor.userId().orElse(null));
        long id;
        try {
            id = jdbc.queryForObject("""
                    INSERT INTO ml.model_promotion (kind, from_model_id, to_model_id, run_id, idempotency_key,
                                                    actor_user_id)
                    VALUES (:kind, :from, :to, :run, :key, :actor) RETURNING id""", params, Long.class);
        } catch (DataIntegrityViolationException e) {
            // Wyścig z inną procedurą (model_promotion_one_running) albo z tym samym kluczem — stan się zmienił.
            throw new ConflictException(ConflictException.INVALID_STATE, "Trwa inna procedura wydania");
        }
        String fromVersion = from == null ? null : from.row().version();
        audit.write(kind == PromotionKind.PROMOTE ? AuditWriter.MODEL_PROMOTION_STARTED
                        : AuditWriter.MODEL_ROLLBACK_STARTED, "model", to.row().version(),
                fromVersion == null ? Map.of("promotion_id", id) : Map.of("promotion_id", id, "from", fromVersion));
        events.publishEvent(new PromotionRequested(id, kind, fromVersion, to.row().version()));
        return id;
    }

    /**
     * Ten sam klucz, rodzaj i wersja docelowa → ta sama procedura; inaczej konflikt. Bez porównania ze stanem bieżącym
     * (champion): po zakończonej procedurze champion jest już inny, a ponowienie, np. po timeoucie przeglądarki, ma
     * dostać tę samą procedurę (review #105).
     */
    private Optional<Long> replay(UUID key, PromotionKind kind, String toVersion) {
        return jdbc.query("""
                SELECT p.id, p.kind, t.model_version AS to_version
                FROM ml.model_promotion p
                JOIN ml.model_registry t ON t.id = p.to_model_id
                WHERE p.idempotency_key = :key""", Map.of("key", key), (rs, i) -> {
            boolean same = kind(rs.getString("kind")) == kind && rs.getString("to_version").equals(toVersion);
            if (!same) {
                throw new ConflictException(ConflictException.IDEMPOTENCY_KEY_REUSED,
                        "Klucz użyty w innym poleceniu");
            }
            return rs.getLong("id");
        }).stream().findFirst();
    }

    // ---------- pomocnicze odczyty ----------

    /** Wiersz rejestru z polami, których nie ma w widoku (id, migawka treningowa, wersja Lambdy, powód odrzucenia). */
    record Registered(long id, ModelRow row, Long trainSnapshotId, Integer lambdaVersion, Long runId,
                      String rejectedReason) {
    }

    private List<Registered> rows(String version) {
        var params = new MapSqlParameterSource("version", version);
        return jdbc.query(ROWS, params, (rs, i) -> {
            var status = ModelStatus.valueOf(rs.getString("status").toUpperCase(Locale.ROOT));
            Long runId = longOrNull(rs, "pipeline_run_id");
            var row = new ModelRow(rs.getString("model_version"), status,
                    rs.getObject("created_at", OffsetDateTime.class),
                    rs.getObject("champion_from", OffsetDateTime.class),
                    status == ModelStatus.CHAMPION ? null : rs.getObject("champion_to", OffsetDateTime.class),
                    doubleOrNull(rs, "roc_auc"), doubleOrNull(rs, "fpr_at_ai_min"), rs.getString("feature_schema"),
                    rs.getString("spacy_model"), runId);
            return new Registered(rs.getLong("id"), row, longOrNull(rs, "train_snapshot_id"),
                    integer(rs, "lambda_version"), runId, null);
        });
    }

    private Registered registered(String version) {
        if (version == null) {
            throw new NotFoundException("Model", "brak wersji");
        }
        Registered model = rows(version).stream().findFirst().orElseThrow(() -> new NotFoundException("Model", version));
        String reason = jdbc.queryForObject("SELECT rejected_reason FROM ml.model_registry WHERE id = :id",
                Map.of("id", model.id()), String.class);
        return new Registered(model.id(), model.row(), model.trainSnapshotId(), model.lambdaVersion(), model.runId(),
                reason);
    }

    private Optional<Registered> champion() {
        return rows(null).stream().filter(m -> m.row().status() == ModelStatus.CHAMPION).findFirst();
    }

    /**
     * Blokada wiersza modelu do końca transakcji: promocja i odrzucenie tego samego challengera wykonują się po kolei,
     * więc druga operacja widzi wynik pierwszej.
     */
    private void lock(String version) {
        jdbc.queryForList("SELECT id FROM ml.model_registry WHERE model_version = :version FOR UPDATE",
                new MapSqlParameterSource("version", version), Long.class);
    }

    private boolean beingReleased(Registered model) {
        return jdbc.queryForObject("SELECT count(*) FROM ml.model_promotion WHERE status = 'RUNNING' AND to_model_id = :id",
                Map.of("id", model.id()), Long.class) > 0;
    }

    private Optional<Long> runningPromotion() {
        return jdbc.queryForList("SELECT id FROM ml.model_promotion WHERE status = 'RUNNING'", Map.of(), Long.class)
                .stream().findFirst();
    }

    /** Cel przywrócenia: zarchiwizowany były champion z wersją Lambdy (alias wskazuje istniejącą wersję). */
    private static boolean rollbackTarget(Registered model) {
        return model.row().status() == ModelStatus.ARCHIVED && model.lambdaVersion() != null
                && model.row().championFrom() != null;
    }

    private Optional<EvaluationReport> report(Registered challenger) {
        List<Map<String, Object>> reports = jdbc.queryForList("""
                SELECT e.id, e.promotable, CAST(e.gates AS text) AS gates, e.champion_model_id,
                       cm.model_version AS champion_version, d.name AS test_set, d.sample_count AS test_size
                FROM ml.evaluation_report e
                JOIN ml.dataset_snapshot d ON d.id = e.test_snapshot_id
                LEFT JOIN ml.model_registry cm ON cm.id = e.champion_model_id
                WHERE e.challenger_model_id = :id
                ORDER BY e.created_at DESC, e.id DESC LIMIT 1""", Map.of("id", challenger.id()));
        if (reports.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> e = reports.getFirst();
        long reportId = ((Number) e.get("id")).longValue();
        Long championId = e.get("champion_model_id") == null ? null : ((Number) e.get("champion_model_id")).longValue();
        List<GateResult> gates = gates((String) e.get("gates"));
        Map<String, Metric> metrics = metrics(reportId);
        int testSize = ((Number) e.get("test_size")).intValue();
        Optional<ReportDetails> details = reportSections.details(challenger.row().version());
        return Optional.of(new EvaluationReport((String) e.get("champion_version"), challenger.row().version(),
                (String) e.get("test_set"), testSize, gates, (Boolean) e.get("promotable"),
                comparisons(metrics, championId, challenger.id()),
                slices(metrics, championId, challenger.id(), gates),
                new Calibration(details.map(ReportDetails::calibrationChampion).orElse(List.of()),
                        details.map(ReportDetails::calibrationChallenger).orElse(List.of()),
                        value(metrics, championId, "ece"), value(metrics, challenger.id(), "ece")),
                details.map(ReportDetails::confusion).orElse(List.of()),
                details.map(ReportDetails::importance).orElse(List.of()), dataset(challenger, (String) e.get("test_set"), testSize)));
    }

    private static List<GateResult> gates(String json) {
        List<GateResult> gates = new ArrayList<>();
        for (JsonNode g : JSON.readTree(json)) {
            gates.add(new GateResult(text(g, "code"), text(g, "label"), text(g, "rule"), number(g, "champion_value"),
                    number(g, "challenger_value"), number(g, "delta"), number(g, "ci_low"), number(g, "ci_high"),
                    g.path("passed").asBoolean(false), g.path("blocking").asBoolean(true), text(g, "detail")));
        }
        return gates;
    }

    /** Wiersz {@code ml.evaluation_metric}; klucz: model, metryka, wycinek. */
    record Metric(long modelId, String name, String sliceType, String sliceValue, int n, double value, Double ciLow,
                  Double ciHigh) {

        String key() {
            return key(modelId, name, sliceType, sliceValue);
        }

        static String key(long modelId, String name, String sliceType, String sliceValue) {
            return modelId + "|" + name + "|" + sliceType + "|" + sliceValue;
        }
    }

    private Map<String, Metric> metrics(long reportId) {
        Map<String, Metric> metrics = new LinkedHashMap<>();
        jdbc.query("""
                SELECT model_id, metric_name, slice_type, slice_value, n, value, ci_low, ci_high
                FROM ml.evaluation_metric WHERE report_id = :report
                ORDER BY slice_type, slice_value NULLS FIRST, metric_name""", Map.of("report", reportId), rs -> {
            var metric = new Metric(rs.getLong("model_id"), rs.getString("metric_name"), rs.getString("slice_type"),
                    rs.getString("slice_value"), rs.getInt("n"), rs.getDouble("value"), doubleOrNull(rs, "ci_low"),
                    doubleOrNull(rs, "ci_high"));
            metrics.put(metric.key(), metric);
        });
        return metrics;
    }

    /** Metryki całego zbioru, które mają oba modele; przedział ufności różnicy zapisany przy challengerze. */
    private static List<MetricComparison> comparisons(Map<String, Metric> metrics, Long championId, long challengerId) {
        if (championId == null) {
            return List.of();
        }
        List<MetricComparison> result = new ArrayList<>();
        for (Metric challenger : metrics.values()) {
            if (challenger.modelId() != challengerId || !"ALL".equals(challenger.sliceType())) {
                continue;
            }
            Metric champion = metrics.get(Metric.key(championId, challenger.name(), "ALL", null));
            if (champion != null) {
                result.add(new MetricComparison(challenger.name(), champion.value(), challenger.value(),
                        challenger.value() - champion.value(), challenger.ciLow(), challenger.ciHigh()));
            }
        }
        return result;
    }

    /**
     * ROC AUC w przekrojach domen i generatorów. Wynik przekroju to wynik bramki, która go obejmuje (G4 — domeny, G5 —
     * generatory) — baza nie zapisuje wyniku pojedynczego przekroju, a panel go nie liczy.
     */
    private static List<SliceComparison> slices(Map<String, Metric> metrics, Long championId, long challengerId,
                                                List<GateResult> gates) {
        if (championId == null) {
            return List.of();
        }
        Map<SliceType, Boolean> gatePassed = new HashMap<>();
        gates.forEach(g -> {
            if ("G4".equals(g.code())) {
                gatePassed.put(SliceType.DOMAIN, g.passed());
            } else if ("G5".equals(g.code())) {
                gatePassed.put(SliceType.GENERATOR, g.passed());
            }
        });
        List<SliceComparison> result = new ArrayList<>();
        for (Metric challenger : metrics.values()) {
            if (challenger.modelId() != challengerId || "ALL".equals(challenger.sliceType())
                    || !"roc_auc".equals(challenger.name())) {
                continue;
            }
            Metric champion = metrics.get(Metric.key(championId, "roc_auc", challenger.sliceType(),
                    challenger.sliceValue()));
            if (champion != null) {
                var type = SliceType.valueOf(challenger.sliceType());
                result.add(new SliceComparison(type, challenger.sliceValue(), challenger.n(), champion.value(),
                        challenger.value(), challenger.value() - champion.value(),
                        gatePassed.getOrDefault(type, true)));
            }
        }
        return result;
    }

    /** Wartość metryki całego zbioru albo {@code NaN}, gdy jej nie ma (np. ECE raportu sprzed kalibracji). */
    private static double value(Map<String, Metric> metrics, Long modelId, String name) {
        if (modelId == null) {
            return Double.NaN;
        }
        Metric metric = metrics.get(Metric.key(modelId, name, "ALL", null));
        return metric == null ? Double.NaN : metric.value();
    }

    /** Skład zbioru treningowego z migawki ({@code counts}: liczby według etykiety, jeśli zapisane). */
    private DatasetSummary dataset(Registered challenger, String testSet, int testSize) {
        if (challenger.trainSnapshotId() == null) {
            return new DatasetSummary(0, 0, 0, List.of(), testSet, testSize, null);
        }
        Map<String, Object> s = jdbc.queryForMap("""
                SELECT sample_count, CAST(counts AS text) AS counts, manifest_s3_uri
                FROM ml.dataset_snapshot WHERE id = :id""", Map.of("id", challenger.trainSnapshotId()));
        JsonNode counts = JSON.readTree((String) s.get("counts"));
        return new DatasetSummary(((Number) s.get("sample_count")).intValue(), counts.path("human").asInt(0),
                counts.path("ai").asInt(0), List.of(), testSet, testSize, (String) s.get("manifest_s3_uri"));
    }

    // ---------- mapowanie wartości ----------

    private static PromotionKind kind(String value) {
        return PromotionKind.valueOf(value.toUpperCase(Locale.ROOT));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    private static Double number(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asDouble();
    }

    private static Integer integer(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static Long longOrNull(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static Double doubleOrNull(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }
}
