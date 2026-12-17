package detector.admin.persistence;

import static detector.admin.persistence.DbFixtures.CHECK_VIOLATION;
import static detector.admin.persistence.DbFixtures.assertRejected;
import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.PostgresContainerConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Partycje logu ocen i retencja 90 dni przez usuwanie całych partycji (etap IV, D6, rys. 25). Daty są jawne
 * (parametr p_today), więc test nie zależy od dnia uruchomienia; DDL w transakcji testu jest wycofywany.
 */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
@Transactional
class PartitionMaintenanceTest {

    @Autowired
    JdbcTemplate jdbc;

    private List<String> maintain(String today) {
        return jdbc.queryForList("SELECT obs.maintain_partitions(?::date)", String.class, today);
    }

    private void logRow(String createdAt) {
        jdbc.update("""
                INSERT INTO obs.inference_log (created_at, request_id, model_version, feature_schema_version,
                    text_sha256, char_count, token_count, ai_probability, logit, category, out_of_distribution,
                    features, window_count, mixed_content_flag, processing_ms)
                VALUES (?::timestamptz, gen_random_uuid(), 'v1.1', '2', ?, 100, 300, 0.2, -1.4, 'human_style', false,
                        '{0.5}', 1, false, 80)""", createdAt, DbFixtures.sha256(createdAt));
    }

    private String partitionOf(String createdAt) {
        return jdbc.queryForObject("SELECT tableoid::regclass::text FROM obs.inference_log WHERE created_at = ?::timestamptz",
                String.class, createdAt);
    }

    @Test
    void migrationCreatedCurrentAndNextTwoMonths() {
        Integer current = jdbc.queryForObject("""
                SELECT count(*) FROM pg_inherits
                 WHERE inhparent = 'obs.inference_log'::regclass
                   AND inhrelid::regclass::text = 'obs.inference_log_y' || to_char(now() AT TIME ZONE 'UTC', 'YYYY')
                                                  || 'm' || to_char(now() AT TIME ZONE 'UTC', 'MM')""", Integer.class);
        assertThat(current).isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_inherits WHERE inhparent = 'obs.inference_log'::regclass",
                Integer.class)).isGreaterThanOrEqualTo(3);
    }

    @Test
    void createsCurrentMonthAndTwoAheadOnce() {
        assertThat(maintain("2026-01-15")).containsExactly(
                "created obs.inference_log_y2026m01", "created obs.inference_log_y2026m02", "created obs.inference_log_y2026m03");
        assertThat(maintain("2026-01-20")).isEmpty();
    }

    @Test
    void dropsWholePartitionsOlderThanRetention() {
        maintain("2026-01-15");
        logRow("2026-01-10T12:00:00Z");
        logRow("2026-03-31T12:00:00Z");

        // Próg: 2026-06-01 − 90 dni = 2026-03-03. Partycje styczeń i luty kończą się przed progiem, marzec nie.
        List<String> actions = maintain("2026-06-01");

        assertThat(actions).contains("dropped obs.inference_log_y2026m01", "dropped obs.inference_log_y2026m02")
                .doesNotContain("dropped obs.inference_log_y2026m03");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM obs.inference_log WHERE created_at < '2026-02-01'", Integer.class))
                .isZero();
        assertThat(partitionOf("2026-03-31T12:00:00Z")).isEqualTo("obs.inference_log_y2026m03");
    }

    @Test
    void partitionBoundsAreUtcWhateverTheSessionTimeZone() {
        jdbc.execute("SET LOCAL TIME ZONE 'Europe/Warsaw'");
        maintain("2026-01-15");
        // 23:30 UTC 31 stycznia to już 1 lutego w Warszawie — wiersz należy do partycji stycznia (UTC).
        logRow("2026-01-31T23:30:00Z");
        assertThat(partitionOf("2026-01-31T23:30:00Z")).isEqualTo("obs.inference_log_y2026m01");
    }

    @Test
    void rowWithoutPartitionIsRejected() {
        assertRejected(CHECK_VIOLATION, "no partition", () -> logRow("2031-05-01T00:00:00Z"));
    }

    @Test
    void refusesRetentionShorterThanAMonth() {
        assertRejected("P0001", "retencja", () -> jdbc.queryForList("SELECT obs.maintain_partitions(current_date, 7)", String.class));
    }
}
