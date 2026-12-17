package detector.admin.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.HexFormat;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Minimalne poprawne wiersze dla testów schematu. Wstawiane zwykłym SQL jako {@code tai_app}, czyli z tymi samymi
 * uprawnieniami co aplikacja, w transakcji testu (wycofywanej po teście).
 */
public final class DbFixtures {

    static final String UNIQUE_VIOLATION = "23505";
    static final String CHECK_VIOLATION = "23514";
    static final String FOREIGN_KEY_VIOLATION = "23503";
    static final String INSUFFICIENT_PRIVILEGE = "42501";

    private final JdbcTemplate jdbc;
    private int counter;

    public DbFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long user() {
        return jdbc.queryForObject("INSERT INTO core.app_user (username, password_hash) VALUES (?, 'x') RETURNING id",
                Long.class, "admin-" + next());
    }

    public short featureSchemaV2() {
        return jdbc.queryForObject("SELECT id FROM core.feature_schema WHERE version = '2'", Short.class);
    }

    /** Próbka ludzka jak w aplikacji: id z sekwencji przed INSERT, żeby group_id = id (V3). */
    public long humanSample() {
        long id = jdbc.queryForObject("SELECT nextval(pg_get_serial_sequence('core.sample', 'id'))", Long.class);
        jdbc.update("""
                INSERT INTO core.sample (id, label, status, acquisition_channel, group_id, split_bucket)
                VALUES (?, 'human', 'validated', 'admin_upload', ?, 42)""", id, id);
        return id;
    }

    public long aiSample(long groupId) {
        return jdbc.queryForObject("""
                INSERT INTO core.sample (label, status, acquisition_channel, group_id, split_bucket)
                VALUES ('ai', 'validated', 'pipeline', ?, 42) RETURNING id""", Long.class, groupId);
    }

    public void sampleText(long sampleId, String text) {
        jdbc.update("INSERT INTO core.sample_text (sample_id, raw_text, text_sha256, char_count) VALUES (?, ?, ?, ?)",
                sampleId, text, sha256(text), text.codePointCount(0, text.length()));
    }

    public short generator() {
        int n = next();
        return jdbc.queryForObject("""
                INSERT INTO ml.llm_catalog (family, version, quantization, runtime, s3_uri, sha256, size_bytes, license)
                VALUES ('bielik', ?, 'Q4_K_M', 'llama.cpp', ?, ?, 1000, 'apache-2.0') RETURNING id""",
                Short.class, "v" + n, "s3://bucket/llm/" + n + ".gguf", sha256("weights-" + n));
    }

    public long template() {
        return jdbc.queryForObject("""
                INSERT INTO ml.prompt_template (name, version, mode, template_text)
                VALUES (?, 1, 'continuation', 'Kontynuuj: {tekst}') RETURNING id""", Long.class, "szablon-" + next());
    }

    /** Uruchomienie w podanym stanie; stany końcowe dostają finished_at, a FAILED — kod błędu (V5). */
    public long run(String status) {
        boolean terminal = status.equals("PROMOTED") || status.equals("REJECTED") || status.equals("FAILED")
                || status.equals("CANCELLED");
        return jdbc.queryForObject("""
                INSERT INTO ml.pipeline_run (status, queue, generator_id, prompt_template_id, idempotency_key,
                                             finished_at, failure_code)
                VALUES (?, 'spot', ?, ?, gen_random_uuid(), ?, ?) RETURNING id""", Long.class,
                status, generator(), template(), terminal ? java.sql.Timestamp.valueOf("2026-12-01 10:00:00") : null,
                status.equals("FAILED") ? "TIMEOUT" : null);
    }

    public long model(String version, String status) {
        return jdbc.queryForObject("""
                INSERT INTO ml.model_registry (model_version, status, artifact_s3_uri, model_sha256, artifact_sha256,
                                               feature_schema_id, spacy_model, spacy_version, xgboost_version,
                                               features_package_version, lambda_version, rejected_at, rejected_reason)
                VALUES (?, ?, ?, ?, ?, ?, 'pl_core_news_md', '3.8.0', '3.1.0', '0.1.0', ?, ?, ?) RETURNING id""",
                Long.class, version, status, "s3://bucket/models/" + version + "/", sha256(version),
                sha256("checksums-" + version), featureSchemaV2(),
                status.equals("champion") ? 7 : null,
                status.equals("rejected") ? java.sql.Timestamp.valueOf("2026-12-01 10:00:00") : null,
                status.equals("rejected") ? "G1" : null);
    }

    public long testSnapshot(String name, boolean frozen, boolean retired) {
        return jdbc.queryForObject("""
                INSERT INTO ml.dataset_snapshot (purpose, name, feature_schema_id, pool_policy, split_policy,
                                                 sample_count, frozen_at, retired_at)
                VALUES ('test', ?, ?, '{}', '{}', 0, ?, ?) RETURNING id""", Long.class, name, featureSchemaV2(),
                frozen ? java.sql.Timestamp.valueOf("2026-11-30 10:00:00") : null,
                retired ? java.sql.Timestamp.valueOf("2026-12-01 10:00:00") : null);
    }

    private int next() {
        return ++counter;
    }

    public static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Sprawdza, że baza odrzuciła instrukcję z danym SQLSTATE, a dla naruszeń ograniczeń — także że zadziałało
     * właściwe ograniczenie (nazwa w komunikacie PostgreSQL). Musi być ostatnią instrukcją testu: po błędzie
     * transakcja jest przerwana.
     */
    public static void assertRejected(String sqlState, String constraintOrNull, Runnable statement) {
        Throwable thrown = catchThrowable(statement::run);
        assertThat(thrown).as("baza powinna odrzucić instrukcję").isNotNull();
        SQLException sql = rootSql(thrown);
        assertThat((Throwable) sql).as("przyczyna: SQLException").isNotNull();
        assertThat(sql.getSQLState()).as(sql.getMessage()).isEqualTo(sqlState);
        if (constraintOrNull != null) {
            assertThat(sql.getMessage()).contains(constraintOrNull);
        }
    }

    private static SQLException rootSql(Throwable t) {
        SQLException found = null;
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (c instanceof SQLException s) {
                found = s;
            }
        }
        return found;
    }
}
