package detector.admin.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.PostgresContainerConfiguration;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** Migracje V1–V8 i dane słownikowe (etap IV, podrozdz. 7.9). Zgodność listy cech z pakietem: test w Pythonie. */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
class ReferenceDataTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Flyway flyway;

    @Test
    void allMigrationsAppliedAsTheOwnerRole() {
        // Historia migracji czytana przez Flyway (połączenie tai_migrator): tai_app nie ma do niej dostępu.
        assertThat(flyway.info().applied()).hasSize(8)
                .allSatisfy(m -> assertThat(m.getState().isFailed()).isFalse())
                .extracting(MigrationInfo::getInstalledBy)
                .containsOnly("tai_owner");
    }

    @Test
    void applicationCannotReadMigrationHistory() {
        DbFixtures.assertRejected(DbFixtures.INSUFFICIENT_PRIVILEGE, null,
                () -> jdbc.queryForList("SELECT version FROM public.flyway_schema_history", String.class));
    }

    @Test
    void featureSchemaV2Has38Features() {
        assertThat(jdbc.queryForObject("""
                SELECT cardinality(feature_names) FROM core.feature_schema WHERE version = '2' AND feature_count = 38""",
                Integer.class)).isEqualTo(38);
    }

    @Test
    void settingsHaveDefaults() {
        assertThat(jdbc.queryForObject("SELECT value::text FROM core.app_setting WHERE key = 'retrain.min_new_samples'",
                String.class)).isEqualTo("50");
        assertThat(jdbc.queryForObject("SELECT value::text FROM core.app_setting WHERE key = 'eval.max_fpr_threshold'",
                String.class)).isEqualTo("0.04");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM core.app_setting WHERE key LIKE 'gate.%'", Integer.class))
                .isEqualTo(6);
    }

    @Test
    void temporaryDomainListIsSeeded() {
        assertThat(jdbc.queryForList("SELECT code FROM core.domain WHERE active ORDER BY code", String.class))
                .containsExactly("blog", "forum", "literatura", "nauka", "publicystyka", "urzedowy");
    }

    @Test
    void modelVersionsStartAfterV1() {
        assertThat(jdbc.queryForObject("SELECT start_value FROM pg_sequences WHERE schemaname = 'ml' AND sequencename = 'model_version_seq'",
                Long.class)).isEqualTo(2);
    }
}
