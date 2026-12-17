package detector.admin.persistence.adminui;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.port.OverviewPort;
import detector.admin.application.port.contract.OverviewPortContractTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.junit.jupiter.api.AfterEach;
import org.springframework.transaction.PlatformTransactionManager;

@SpringBootTest
@Import(PostgresContainerConfiguration.class)
class OverviewAdapterContractTest extends OverviewPortContractTest {

    @Autowired PlatformTransactionManager transactions;
    private RollbackAfterEach tx;

    @Autowired OverviewAdapter adapter;

    @Override
    protected OverviewPort newPort() {
        if (tx == null) {
            tx = new RollbackAfterEach(transactions);
        }
        tx.begin();
        return adapter;
    }

    @AfterEach
    void rollback() {
        if (tx != null) {
            tx.rollback();
        }
    }
}
