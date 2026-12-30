package detector.admin.maintenance;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.persistence.DbFixtures;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * UC-S2 na prawdziwej bazie: agregaty tygodni z usuwanych partycji, usunięcie partycji i zdarzeń jobów. Daty są
 * jawne, a DDL i zapisy w transakcji testu są wycofywane. Tydzień od poniedziałku 28.12.2026 leży w partycjach
 * grudnia i stycznia, więc sprawdza agregat obejmujący partycję, która zostaje.
 */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
@Transactional
class RetentionStoreTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transactions;

    RetentionStore store;

    @BeforeEach
    void setUp() {
        store = new RetentionStore(jdbc, new TransactionTemplate(transactions));
        jdbc.queryForList("SELECT obs.maintain_partitions('2026-12-01'::date)", String.class);
    }

    private void evaluation(String createdAt, String model, double probability, boolean ood, String... oodFeatures) {
        jdbc.update("""
                INSERT INTO obs.inference_log (created_at, request_id, model_version, feature_schema_version,
                    text_sha256, char_count, token_count, ai_probability, logit, category, out_of_distribution,
                    ood_features, top_features, features, window_count, mixed_content_flag, processing_ms)
                VALUES (?::timestamptz, gen_random_uuid(), ?, '2', ?, 100, 300, ?, 0.1, 'ambiguous', ?,
                        ?::text[], '{TTR}', '{0.5}', 1, false, 80)""",
                createdAt, model, DbFixtures.sha256(createdAt + probability), probability, ood,
                "{" + String.join(",", oodFeatures) + "}");
    }

    private void rejection(String createdAt) {
        jdbc.update("""
                INSERT INTO obs.inference_log (created_at, request_id, model_version, feature_schema_version,
                    text_sha256, char_count, token_count, error_code, processing_ms)
                VALUES (?::timestamptz, gen_random_uuid(), 'v1.1', '2', ?, 10, 5, 'TEXT_TOO_SHORT', 3)""",
                createdAt, DbFixtures.sha256(createdAt));
    }

    private Map<String, Object> week(String model, String weekStart) {
        return jdbc.queryForMap("""
                SELECT request_count, ood_count, prediction_histogram::text AS histogram,
                       top_ood_features::text AS top_ood, feature_psi::text AS psi
                  FROM obs.drift_weekly_summary WHERE model_version = ? AND week_start = ?::date""", model, weekStart);
    }

    private boolean partitionExists(String name) {
        return jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, "obs." + name);
    }

    @Test
    void aggregatesWeeksOfTheDroppedPartitionBeforeDroppingIt() {
        evaluation("2026-12-28T10:00:00Z", "v1.1", 0.05, true, "TTR", "MTLD");
        evaluation("2026-12-30T10:00:00Z", "v1.1", 0.95, true, "TTR");
        evaluation("2027-01-02T23:59:59Z", "v1.1", 1.0, false);
        evaluation("2026-12-30T11:00:00Z", "v2", 0.5, false);
        rejection("2026-12-29T10:00:00Z");
        evaluation("2027-01-20T10:00:00Z", "v1.1", 0.3, false);

        // 10.04.2027 − 90 dni = 10.01.2027: usuwamy grudzień (górna granica 1.01), styczeń zostaje.
        RetentionStore.PartitionResult result = store.maintainPartitions(LocalDate.parse("2027-04-10"), 90, 2);

        assertThat(result.weeksAggregated()).isEqualTo(2);
        assertThat(result.changes()).contains("dropped obs.inference_log_y2026m12");
        assertThat(partitionExists("inference_log_y2026m12")).isFalse();
        assertThat(partitionExists("inference_log_y2027m01")).isTrue();
        assertThat(week("v1.1", "2026-12-28")).containsEntry("request_count", 3L).containsEntry("ood_count", 2L)
                .containsEntry("histogram", "{1,0,0,0,0,0,0,0,0,2}")
                .containsEntry("top_ood", "[{\"count\": 2, \"feature\": \"TTR\"}, {\"count\": 1, \"feature\": \"MTLD\"}]")
                .containsEntry("psi", "{}");
        assertThat(week("v2", "2026-12-28")).containsEntry("request_count", 1L)
                .containsEntry("histogram", "{0,0,0,0,0,1,0,0,0,0}").containsEntry("top_ood", "[]");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM obs.drift_weekly_summary WHERE week_start = '2027-01-18'",
                Integer.class)).isZero();
    }

    @Test
    void laterRunKeepsTheExistingWeekAndAddsTheNewOnes() {
        evaluation("2026-12-30T10:00:00Z", "v1.1", 0.95, true, "TTR");
        evaluation("2027-01-02T10:00:00Z", "v1.1", 0.15, false);
        evaluation("2027-01-20T10:00:00Z", "v1.1", 0.3, false);
        store.maintainPartitions(LocalDate.parse("2027-04-10"), 90, 2);

        // 15.05.2027 − 90 dni = 14.02.2027: teraz usuwamy styczeń. Tydzień 28.12 już ma agregat z obu partycji.
        RetentionStore.PartitionResult result = store.maintainPartitions(LocalDate.parse("2027-05-15"), 90, 2);

        assertThat(result.weeksAggregated()).isEqualTo(1);
        assertThat(week("v1.1", "2026-12-28")).containsEntry("request_count", 2L);
        assertThat(week("v1.1", "2027-01-18")).containsEntry("request_count", 1L);
        assertThat(partitionExists("inference_log_y2027m01")).isFalse();
    }

    @Test
    void nothingToDropMeansNoAggregates() {
        evaluation("2026-12-30T10:00:00Z", "v1.1", 0.95, true, "TTR");

        RetentionStore.PartitionResult result = store.maintainPartitions(LocalDate.parse("2027-01-15"), 90, 2);

        assertThat(result.weeksAggregated()).isZero();
        assertThat(result.changes()).noneMatch(change -> change.startsWith("dropped"));
        assertThat(partitionExists("inference_log_y2027m03")).isTrue();
    }

    @Test
    void deletesOnlyJobEventsOlderThanTheCutoff() {
        jdbc.update("""
                INSERT INTO ml.job_event (event_id, source, type, received_at, payload)
                VALUES ('old', 'worker', 'progress', '2026-11-01T00:00:00Z', '{}'),
                       ('new', 'worker', 'progress', '2026-12-20T00:00:00Z', '{}')""");

        int deleted = store.deleteJobEventsBefore(Instant.parse("2026-11-24T00:00:00Z"));

        assertThat(deleted).isOne();
        assertThat(jdbc.queryForList("SELECT event_id FROM ml.job_event WHERE event_id IN ('old', 'new')",
                String.class)).isEqualTo(List.of("new"));
    }
}
