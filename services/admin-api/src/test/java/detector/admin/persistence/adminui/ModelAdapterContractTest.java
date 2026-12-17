package detector.admin.persistence.adminui;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.port.ModelPort;
import detector.admin.application.port.contract.ModelPortContractTest;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Kontrakt {@link ModelPort} z P03 na realizacji z bazą (P09); dane z {@link ModelSeed} w transakcji wycofywanej po
 * każdym teście ({@link RollbackAfterEach}).
 */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
class ModelAdapterContractTest extends ModelPortContractTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ModelAdapter adapter;

    @Autowired
    PlatformTransactionManager transactions;

    private RollbackAfterEach tx;

    @Override
    protected ModelPort newPort() {
        tx = new RollbackAfterEach(transactions);
        tx.begin();
        new ModelSeed(jdbc, true);
        return adapter;
    }

    @AfterEach
    void rollback() {
        tx.rollback();
    }
}
