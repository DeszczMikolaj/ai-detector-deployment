package detector.admin.persistence;

import static detector.admin.persistence.DbFixtures.INSUFFICIENT_PRIVILEGE;
import static detector.admin.persistence.DbFixtures.assertRejected;
import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.PostgresContainerConfiguration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Uprawnienia ról bazy (etap IV, tab. 29): aplikacja bez DDL i z tabelami tylko do dopisywania; rola analiz bez tekstów. */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
@Transactional
class RolePrivilegesTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PostgreSQLContainer postgres;

    DbFixtures db;

    @BeforeEach
    void fixtures() {
        db = new DbFixtures(jdbc);
    }

    private JdbcTemplate readonly() {
        return new JdbcTemplate(new DriverManagerDataSource(postgres.getJdbcUrl(),
                PostgresContainerConfiguration.READONLY_USER, PostgresContainerConfiguration.READONLY_PASSWORD));
    }

    @Test
    void applicationConnectsAsTaiApp() {
        assertThat(jdbc.queryForObject("SELECT current_user", String.class)).isEqualTo("tai_app");
    }

    @Test
    void allObjectsAreOwnedByTaiOwner() {
        List<String> foreign = jdbc.queryForList("""
                SELECT n.nspname || '.' || c.relname
                  FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                 WHERE n.nspname IN ('core', 'ml', 'obs') AND pg_get_userbyid(c.relowner) <> 'tai_owner'""", String.class);
        assertThat(foreign).isEmpty();
    }

    @Test
    void auditLogAcceptsInserts() {
        jdbc.update("INSERT INTO core.audit_log (action, target_type, target_id) VALUES ('sample.approve', 'sample', '1')");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM core.audit_log", Integer.class)).isOne();
    }

    @Test
    void auditLogCannotBeChanged() {
        jdbc.update("INSERT INTO core.audit_log (action, target_type) VALUES ('setting.update', 'setting')");
        assertRejected(INSUFFICIENT_PRIVILEGE, null, () -> jdbc.update("UPDATE core.audit_log SET action = 'x'"));
    }

    @Test
    void auditLogCannotBeDeleted() {
        assertRejected(INSUFFICIENT_PRIVILEGE, null, () -> jdbc.update("DELETE FROM core.audit_log"));
    }

    @Test
    void snapshotMembersCannotBeRemoved() {
        assertRejected(INSUFFICIENT_PRIVILEGE, null, () -> jdbc.update("DELETE FROM ml.dataset_snapshot_member"));
    }

    @Test
    void promptTemplateOnlyActiveFlagCanChange() {
        long template = db.template();
        assertThat(jdbc.update("UPDATE ml.prompt_template SET active = false WHERE id = ?", template)).isOne();
        assertRejected(INSUFFICIENT_PRIVILEGE, null,
                () -> jdbc.update("UPDATE ml.prompt_template SET template_text = 'inny' WHERE id = ?", template));
    }

    @Test
    void applicationCannotRunDdl() {
        assertRejected(INSUFFICIENT_PRIVILEGE, null, () -> jdbc.execute("CREATE TABLE core.hack (id int)"));
    }

    @Test
    void applicationCanReserveModelVersion() {
        assertThat(jdbc.queryForObject("SELECT nextval('ml.model_version_seq')", Long.class)).isGreaterThanOrEqualTo(2);
    }

    @Test
    void readonlyReadsPipelineAndLogs() {
        assertThat(readonly().queryForObject("SELECT count(*) FROM ml.pipeline_run", Integer.class)).isNotNull();
        assertThat(readonly().queryForObject("SELECT count(*) FROM obs.inference_log", Integer.class)).isNotNull();
        assertThat(readonly().queryForObject("SELECT count(*) FROM core.sample", Integer.class)).isNotNull();
    }

    @Test
    void readonlyCannotReadSampleTexts() {
        assertRejected(INSUFFICIENT_PRIVILEGE, null,
                () -> readonly().queryForObject("SELECT count(*) FROM core.sample_text", Integer.class));
    }

    @Test
    void readonlyCannotReadUsers() {
        assertRejected(INSUFFICIENT_PRIVILEGE, null,
                () -> readonly().queryForObject("SELECT count(*) FROM core.app_user", Integer.class));
    }

    @Test
    void readonlyCannotWrite() {
        assertRejected(INSUFFICIENT_PRIVILEGE, null,
                () -> readonly().update("DELETE FROM obs.drift_weekly_summary"));
    }
}
