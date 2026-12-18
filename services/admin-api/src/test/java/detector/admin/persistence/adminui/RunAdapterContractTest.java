package detector.admin.persistence.adminui;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.port.RunPort;
import detector.admin.application.port.contract.RunPortContractTest;
import detector.admin.persistence.DbFixtures;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** {@link RunAdapter} przechodzi kontrakt portu wspólny z atrapą P03; transakcja testu jest wycofywana ({@link RollbackAfterEach}). */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
class RunAdapterContractTest extends RunPortContractTest {

    @Autowired PlatformTransactionManager transactions;
    private RollbackAfterEach tx;

    @Autowired RunAdapter adapter;
    @Autowired JdbcTemplate jdbc;

    /** Stan, w którym można wystartować: próg N obniżony do 2, dwie nowe próbki, generator, szablon i zbiór testowy. */
    static void startableState(JdbcTemplate jdbc, DbFixtures db) {
        jdbc.update("UPDATE core.app_setting SET value = '2' WHERE key = ?", Settings.MIN_NEW_SAMPLES);
        db.humanSample();
        db.humanSample();
        db.generator();
        db.template();
        db.testSnapshot("test-kontrakt", true, false);
    }

    @Override
    protected RunPort newPort() {
        if (tx == null) {
            tx = new RollbackAfterEach(transactions);
        }
        tx.begin();
        startableState(jdbc, new DbFixtures(jdbc));
        return adapter;
    }

    @AfterEach
    void rollback() {
        if (tx != null) {
            tx.rollback();
        }
    }
}
