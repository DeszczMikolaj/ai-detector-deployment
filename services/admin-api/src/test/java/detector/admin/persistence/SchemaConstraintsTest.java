package detector.admin.persistence;

import static detector.admin.persistence.DbFixtures.CHECK_VIOLATION;
import static detector.admin.persistence.DbFixtures.FOREIGN_KEY_VIOLATION;
import static detector.admin.persistence.DbFixtures.UNIQUE_VIOLATION;
import static detector.admin.persistence.DbFixtures.assertRejected;
import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.PostgresContainerConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Niezmienniki pilnowane przez bazę (etap IV, D7 i tab. 23): każde ograniczenie ma test, który próbuje je naruszyć
 * jako {@code tai_app}. Każdy test działa w transakcji wycofywanej po teście.
 */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
@Transactional
class SchemaConstraintsTest {

    @Autowired
    JdbcTemplate jdbc;

    DbFixtures db;

    @BeforeEach
    void fixtures() {
        db = new DbFixtures(jdbc);
    }

    @Nested
    class Runs {

        @Test
        void atMostOneActiveRunIncludingAwaitingDecision() {
            db.run("AWAITING_DECISION");
            assertRejected(UNIQUE_VIOLATION, "pipeline_run_one_active", () -> db.run("QUEUED"));
        }

        @Test
        void finishedRunsDoNotBlockANewOne() {
            db.run("FAILED");
            db.run("CANCELLED");
            db.run("PROMOTED");
            db.run("QUEUED");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM ml.pipeline_run", Integer.class)).isEqualTo(4);
        }

        @Test
        void terminalStateRequiresFinishedAt() {
            long run = db.run("QUEUED");
            assertRejected(CHECK_VIOLATION, "pipeline_run_terminal_finished",
                    () -> jdbc.update("UPDATE ml.pipeline_run SET status = 'CANCELLED' WHERE id = ?", run));
        }

        @Test
        void activeStateMustNotHaveFinishedAt() {
            long run = db.run("QUEUED");
            assertRejected(CHECK_VIOLATION, "pipeline_run_terminal_finished",
                    () -> jdbc.update("UPDATE ml.pipeline_run SET finished_at = now() WHERE id = ?", run));
        }

        @Test
        void failedRunRequiresFailureCode() {
            long run = db.run("QUEUED");
            assertRejected(CHECK_VIOLATION, "pipeline_run_failed_has_code", () -> jdbc.update(
                    "UPDATE ml.pipeline_run SET status = 'FAILED', finished_at = now() WHERE id = ?", run));
        }

        @Test
        void excludedInputNeedsReason() {
            long run = db.run("QUEUED");
            long sample = db.humanSample();
            assertRejected(CHECK_VIOLATION, "pipeline_run_input_excluded_has_reason", () -> jdbc.update(
                    "INSERT INTO ml.pipeline_run_input (run_id, sample_id, included) VALUES (?, ?, false)", run, sample));
        }

        @Test
        void jobEventIsDeduplicatedByEventId() {
            String insert = """
                    INSERT INTO ml.job_event (event_id, source, type, payload)
                    VALUES ('c8f9c4b5-76e5-d76a-f980-7011e206042b', 'batch', 'Batch Job State Change', '{}')""";
            jdbc.update(insert);
            assertThat(jdbc.update(insert + " ON CONFLICT DO NOTHING")).isZero();
            assertRejected(UNIQUE_VIOLATION, "job_event_pkey", () -> jdbc.update(insert));
        }
    }

    @Nested
    class Models {

        @Test
        void exactlyOneChampion() {
            db.model("v1.1", "champion");
            assertRejected(UNIQUE_VIOLATION, "model_registry_one_champion", () -> db.model("v2", "champion"));
        }

        @Test
        void championNeedsLambdaVersion() {
            long model = db.model("v2", "challenger");
            assertRejected(CHECK_VIOLATION, "model_registry_champion_has_lambda_version",
                    () -> jdbc.update("UPDATE ml.model_registry SET status = 'champion' WHERE id = ?", model));
        }

        @Test
        void rejectedIffRejectedAt() {
            long model = db.model("v2", "challenger");
            assertRejected(CHECK_VIOLATION, "model_registry_rejected_at",
                    () -> jdbc.update("UPDATE ml.model_registry SET status = 'rejected' WHERE id = ?", model));
        }

        @Test
        void promotionAndRollbackExcludeEachOther() {
            long from = db.model("v1.1", "champion");
            long to = db.model("v2", "challenger");
            String insert = """
                    INSERT INTO ml.model_promotion (kind, from_model_id, to_model_id, idempotency_key)
                    VALUES (?, ?, ?, gen_random_uuid())""";
            jdbc.update(insert, "promote", from, to);
            assertRejected(UNIQUE_VIOLATION, "model_promotion_one_running", () -> jdbc.update(insert, "rollback", to, from));
        }

        @Test
        void importHasNoSourceModel() {
            long from = db.model("v1.1", "champion");
            long to = db.model("v2", "challenger");
            assertRejected(CHECK_VIOLATION, "model_promotion_import_has_no_source", () -> jdbc.update("""
                    INSERT INTO ml.model_promotion (kind, from_model_id, to_model_id, idempotency_key)
                    VALUES ('import', ?, ?, gen_random_uuid())""", from, to));
        }

        @Test
        void sliceAllMetricIsUniqueDespiteNullSliceValue() {
            long champion = db.model("v1.1", "champion");
            long snapshot = db.testSnapshot("test-2026-11", true, false);
            long report = jdbc.queryForObject("""
                    INSERT INTO ml.evaluation_report (challenger_model_id, test_snapshot_id, promotable, gates,
                                                      report_s3_uri, report_sha256)
                    VALUES (?, ?, true, '[]', 's3://bucket/report.json', ?) RETURNING id""",
                    Long.class, champion, snapshot, DbFixtures.sha256("report"));
            String insert = """
                    INSERT INTO ml.evaluation_metric (report_id, model_id, metric_name, slice_type, n, value)
                    VALUES (?, ?, 'tpr_at_fpr', 'ALL', 3576, 0.861)""";
            jdbc.update(insert, report, champion);
            assertRejected(UNIQUE_VIOLATION, "evaluation_metric_key", () -> jdbc.update(insert, report, champion));
        }
    }

    @Nested
    class TestSets {

        @Test
        void oneCurrentFrozenTestSetPerFeatureSchema() {
            db.testSnapshot("test-2026-11", true, false);
            assertRejected(UNIQUE_VIOLATION, "dataset_snapshot_one_current_test",
                    () -> db.testSnapshot("test-2027-01", true, false));
        }

        @Test
        void retiredAndDraftTestSetsDoNotCount() {
            db.testSnapshot("test-2026-11", true, true);
            db.testSnapshot("test-2027-01-draft", false, false);
            db.testSnapshot("test-2027-01", true, false);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM ml.dataset_snapshot", Integer.class)).isEqualTo(3);
        }
    }

    @Nested
    class Samples {

        @Test
        void textHashIsUniqueAlsoForRejectedSamples() {
            long first = db.humanSample();
            jdbc.update("UPDATE core.sample SET status = 'rejected', rejection_reason = 'LOW_QUALITY' WHERE id = ?", first);
            db.sampleText(first, "Ten sam tekst.");
            long second = db.humanSample();
            assertRejected(UNIQUE_VIOLATION, "sample_text_sha256_key", () -> db.sampleText(second, "Ten sam tekst."));
        }

        @Test
        void charCountIsCountedInCodePoints() {
            long sample = db.humanSample();
            String text = "Świetne! 😀";  // emoji: 1 punkt kodowy, 2 znaki char
            db.sampleText(sample, text);
            assertThat(jdbc.queryForObject("SELECT char_count FROM core.sample_text WHERE sample_id = ?", Integer.class, sample))
                    .isEqualTo(10);
        }

        @Test
        void charCountMustMatchText() {
            long sample = db.humanSample();
            assertRejected(CHECK_VIOLATION, "sample_text_char_count", () -> jdbc.update(
                    "INSERT INTO core.sample_text (sample_id, raw_text, text_sha256, char_count) VALUES (?, 'abc', ?, 4)",
                    sample, DbFixtures.sha256("abc")));
        }

        @Test
        void rejectedSampleNeedsReason() {
            long sample = db.humanSample();
            assertRejected(CHECK_VIOLATION, "sample_rejected_has_reason",
                    () -> jdbc.update("UPDATE core.sample SET status = 'rejected' WHERE id = ?", sample));
        }

        @Test
        void adminCannotAddAiSamplesByHand() {
            long human = db.humanSample();
            assertRejected(CHECK_VIOLATION, "sample_ai_channel", () -> jdbc.update("""
                    INSERT INTO core.sample (label, acquisition_channel, group_id, split_bucket)
                    VALUES ('ai', 'admin_upload', ?, 42)""", human));
        }

        @Test
        void humanSampleIsItsOwnGroupRoot() {
            long other = db.humanSample();
            assertRejected(CHECK_VIOLATION, "sample_human_is_group_root", () -> jdbc.update("""
                    INSERT INTO core.sample (label, acquisition_channel, group_id, split_bucket)
                    VALUES ('human', 'admin_upload', ?, 42)""", other));
        }

        @Test
        void aiSampleJoinsTheGroupOfItsSource() {
            long human = db.humanSample();
            long ai = db.aiSample(human);
            assertThat(jdbc.queryForObject("SELECT group_id FROM core.sample WHERE id = ?", Long.class, ai)).isEqualTo(human);
        }

        @Test
        void splitBucketStaysWithinHundred() {
            long human = db.humanSample();
            assertRejected(CHECK_VIOLATION, "split_bucket",
                    () -> jdbc.update("UPDATE core.sample SET split_bucket = 100 WHERE id = ?", human));
        }

        @Test
        void oneGeneratedSamplePerSourceGeneratorAndTemplate() {
            long human = db.humanSample();
            short generator = db.generator();
            long template = db.template();
            String insert = """
                    INSERT INTO core.sample_lineage (generated_sample_id, source_sample_id, generator_id,
                                                     prompt_template_id, seed, attempts)
                    VALUES (?, ?, ?, ?, 7, 1)""";
            jdbc.update(insert, db.aiSample(human), human, generator, template);
            long second = db.aiSample(human);
            assertRejected(UNIQUE_VIOLATION, "sample_lineage_source_generator_template_key",
                    () -> jdbc.update(insert, second, human, generator, template));
        }
    }

    @Nested
    class FeatureVectors {

        private static final String INSERT = """
                INSERT INTO core.sample_features (sample_id, feature_schema_id, feature_count, feature_values)
                VALUES (?, ?, ?, ?::float8[])""";

        private String vector(int length, String special) {
            StringBuilder sb = new StringBuilder("{");
            for (int i = 0; i < length; i++) {
                sb.append(i == 0 && special != null ? special : "0.5").append(i < length - 1 ? "," : "");
            }
            return sb.append('}').toString();
        }

        @Test
        void acceptsAVectorOfTheSchemaLength() {
            jdbc.update(INSERT, db.humanSample(), db.featureSchemaV2(), 38, vector(38, null));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM core.sample_features", Integer.class)).isOne();
        }

        @Test
        void rejectsWrongLength() {
            long sample = db.humanSample();
            assertRejected(CHECK_VIOLATION, "sample_features_length",
                    () -> jdbc.update(INSERT, sample, db.featureSchemaV2(), 38, vector(37, null)));
        }

        @Test
        void rejectsFeatureCountOtherThanTheSchemas() {
            long sample = db.humanSample();
            assertRejected(FOREIGN_KEY_VIOLATION, "sample_features_schema_fk",
                    () -> jdbc.update(INSERT, sample, db.featureSchemaV2(), 37, vector(37, null)));
        }

        @Test
        void rejectsNaN() {
            long sample = db.humanSample();
            assertRejected(CHECK_VIOLATION, "sample_features_finite",
                    () -> jdbc.update(INSERT, sample, db.featureSchemaV2(), 38, vector(38, "NaN")));
        }

        @Test
        void rejectsInfinity() {
            long sample = db.humanSample();
            assertRejected(CHECK_VIOLATION, "sample_features_finite",
                    () -> jdbc.update(INSERT, sample, db.featureSchemaV2(), 38, vector(38, "-Infinity")));
        }

        @Test
        void rejectsNullElement() {
            long sample = db.humanSample();
            assertRejected(CHECK_VIOLATION, "sample_features_finite",
                    () -> jdbc.update(INSERT, sample, db.featureSchemaV2(), 38, vector(38, "NULL")));
        }
    }

    @Nested
    class InferenceLog {

        @Test
        void duplicateMessageFromSqsIsRejectedByPrimaryKey() {
            String insert = """
                    INSERT INTO obs.inference_log (created_at, request_id, model_version, feature_schema_version,
                        text_sha256, char_count, token_count, ai_probability, logit, category, out_of_distribution,
                        features, window_count, mixed_content_flag, processing_ms)
                    VALUES (now(), '0193b2a4-7c1e-7f00-8000-000000000001', 'v1.1', '2', ?, 2400, 512, 0.91, 2.3,
                            'ai_style', false, '{0.5}', 1, false, 120)""";
            String hash = DbFixtures.sha256("tekst klienta, którego nie zapisujemy");
            jdbc.update(insert, hash);
            assertThat(jdbc.update(insert + " ON CONFLICT DO NOTHING", hash)).isZero();
            assertRejected(UNIQUE_VIOLATION, "inference_log", () -> jdbc.update(insert, hash));
        }

        private static final String REJECTION = """
                INSERT INTO obs.inference_log (created_at, request_id, model_version, feature_schema_version,
                    text_sha256, char_count, error_code, token_count, processing_ms)
                VALUES (now(), gen_random_uuid(), 'v1.1', '2', ?, ?, ?, ?, 3)""";

        @Test
        void rejectionIsLoggedWithoutResult() {
            jdbc.update(REJECTION, DbFixtures.sha256("za długi"), 20_001, "TEXT_TOO_LONG", null);
            jdbc.update(REJECTION, DbFixtures.sha256("Krótki tekst."), 13, "TEXT_TOO_SHORT", 2);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM obs.inference_log WHERE error_code IS NOT NULL",
                    Integer.class)).isEqualTo(2);
        }

        @Test
        void rejectionMustNotCarryAResult() {
            assertRejected(CHECK_VIOLATION, "inference_log_outcome", () -> jdbc.update("""
                    INSERT INTO obs.inference_log (created_at, request_id, model_version, feature_schema_version,
                        text_sha256, char_count, error_code, token_count, ai_probability, processing_ms)
                    VALUES (now(), gen_random_uuid(), 'v1.1', '2', ?, 900, 'TEXT_NOT_POLISH', 310, 0.4, 3)""",
                    DbFixtures.sha256("tekst po angielsku")));
        }

        @Test
        void evaluationNeedsTheWholeResult() {
            assertRejected(CHECK_VIOLATION, "inference_log_outcome", () -> jdbc.update("""
                    INSERT INTO obs.inference_log (created_at, request_id, model_version, feature_schema_version,
                        text_sha256, char_count, token_count, ai_probability, logit, category, out_of_distribution,
                        window_count, mixed_content_flag, processing_ms)
                    VALUES (now(), gen_random_uuid(), 'v1.1', '2', ?, 2400, 512, 0.91, 2.3, 'ai_style', false,
                            1, false, 120)""", DbFixtures.sha256("ocena bez wektora cech")));
        }

        @Test
        void emptyTextIsNotLogged() {
            // Pusty tekst po normalizacji to błąd reguły (EMPTY_AFTER_NORMALIZATION): nie ma hasha ani wpisu w logu.
            assertRejected(CHECK_VIOLATION, "char_count_check",
                    () -> jdbc.update(REJECTION, DbFixtures.sha256(""), 0, "TEXT_TOO_SHORT", 0));
        }

        @Test
        void errorCodeIsUpperSnakeCase() {
            assertRejected(CHECK_VIOLATION, "error_code_check",
                    () -> jdbc.update(REJECTION, DbFixtures.sha256("x"), 1, "text_too_short", 1));
        }
    }
}
