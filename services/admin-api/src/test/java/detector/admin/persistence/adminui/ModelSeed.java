package detector.admin.persistence.adminui;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Rejestr modeli do testów adapterów jak po imporcie v1 i jednej promocji: v1 archiwalny (były champion, Lambda 11),
 * v2 champion (Lambda 14), v3 challenger z raportem. Wstawiany jako {@code tai_app} w transakcji testu.
 */
final class ModelSeed {

    static final Timestamp IMPORTED = Timestamp.valueOf("2026-10-15 10:00:00");
    static final Timestamp PROMOTED = Timestamp.valueOf("2026-11-24 09:00:00");
    static final Timestamp REPORTED = Timestamp.valueOf("2026-12-14 08:00:00");

    final JdbcTemplate jdbc;
    final long v1;
    final long v2;
    final long v3;
    final long testSnapshot;
    final long trainSnapshot;
    final long report;

    ModelSeed(JdbcTemplate jdbc, boolean promotable) {
        this.jdbc = jdbc;
        short schema = jdbc.queryForObject("SELECT id FROM core.feature_schema WHERE version = '2'", Short.class);
        testSnapshot = jdbc.queryForObject("""
                INSERT INTO ml.dataset_snapshot (purpose, name, feature_schema_id, pool_policy, split_policy,
                                                 sample_count, frozen_at)
                VALUES ('test', 'test-2026-11', ?, '{}', '{}', 3576, ?) RETURNING id""", Long.class, schema, IMPORTED);
        trainSnapshot = jdbc.queryForObject("""
                INSERT INTO ml.dataset_snapshot (purpose, name, feature_schema_id, pool_policy, split_policy,
                                                 sample_count, counts, manifest_s3_uri, manifest_sha256)
                VALUES ('train', 'train-2026-12', ?, '{}', '{}', 1240, '{"human": 620, "ai": 620}',
                        's3://example-bucket/datasets/3/manifest.json', ?) RETURNING id""", Long.class, schema,
                sha256("manifest"));
        v1 = model("v1", "archived", 11, null, IMPORTED, schema);
        v2 = model("v2", "champion", 14, null, Timestamp.valueOf("2026-11-20 10:00:00"), schema);
        v3 = model("v3", "challenger", null, trainSnapshot, REPORTED, schema);
        promotion("import", null, v1, IMPORTED);
        promotion("promote", v1, v2, PROMOTED);
        report = jdbc.queryForObject("""
                INSERT INTO ml.evaluation_report (champion_model_id, challenger_model_id, test_snapshot_id, promotable,
                                                  gates, report_s3_uri, report_sha256, created_at)
                VALUES (?, ?, ?, ?, CAST(? AS jsonb), 's3://example-bucket/runs/9/report.json', ?, ?)
                RETURNING id""", Long.class, v2, v3, testSnapshot, promotable, gates(promotable), sha256("report"),
                REPORTED);
        metric(v2, "roc_auc", "ALL", null, 0.927, null, null);
        metric(v3, "roc_auc", "ALL", null, 0.934, 0.001, 0.013);
        metric(v2, "fpr_at_ai_min", "ALL", null, 0.048, null, null);
        metric(v3, "fpr_at_ai_min", "ALL", null, 0.041, null, null);
        metric(v3, "ece", "ALL", null, 0.027, null, null);
        metric(v2, "roc_auc", "DOMAIN", "blog", 0.91, null, null);
        metric(v3, "roc_auc", "DOMAIN", "blog", 0.92, null, null);
        metric(v3, "roc_auc", "GENERATOR", "bielik", 0.95, null, null);
    }

    private long model(String version, String status, Integer lambda, Long train, Timestamp created, short schema) {
        return jdbc.queryForObject("""
                INSERT INTO ml.model_registry (model_version, status, artifact_s3_uri, model_sha256, artifact_sha256,
                                               feature_schema_id, train_snapshot_id, spacy_model, spacy_version,
                                               xgboost_version, features_package_version, lambda_version, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'pl_core_news_md', '3.8.0', '3.1.0', '0.1.0', ?, ?) RETURNING id""",
                Long.class, version, status, "s3://example-bucket/models/" + version + "/", sha256(version),
                sha256("checksums-" + version), schema, train, lambda, created);
    }

    private void promotion(String kind, Long from, long to, Timestamp finished) {
        jdbc.update("""
                INSERT INTO ml.model_promotion (kind, from_model_id, to_model_id, status, lambda_version,
                                                idempotency_key, started_at, finished_at)
                VALUES (?, ?, ?, 'DONE', 11, ?, ?, ?)""", kind, from, to, UUID.randomUUID(), finished, finished);
    }

    private void metric(long model, String name, String sliceType, String sliceValue, double value, Double ciLow,
                        Double ciHigh) {
        jdbc.update("""
                INSERT INTO ml.evaluation_metric (report_id, model_id, metric_name, slice_type, slice_value, n, value,
                                                  ci_low, ci_high)
                VALUES (?, ?, ?, ?, ?, 120, ?, ?, ?)""", report, model, name, sliceType, sliceValue, value, ciLow, ciHigh);
    }

    private static String gates(boolean promotable) {
        return """
                [{"code": "G1", "rule": "Δ ROC AUC ≥ −0,005", "champion_value": 0.927, "challenger_value": 0.934,
                  "delta": 0.007, "ci_low": 0.001, "ci_high": 0.013, "passed": %s, "blocking": true},
                 {"code": "G4", "rule": "żadna domena gorsza o więcej niż 0,02", "champion_value": null,
                  "challenger_value": null, "delta": null, "ci_low": null, "ci_high": null, "passed": true,
                  "blocking": true}]""".formatted(promotable);
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
