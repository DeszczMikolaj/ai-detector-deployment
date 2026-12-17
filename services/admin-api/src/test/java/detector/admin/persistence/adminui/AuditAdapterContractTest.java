package detector.admin.persistence.adminui;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.port.AuditPort;
import detector.admin.application.port.NewSample;
import detector.admin.application.port.contract.AuditPortContractTest;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.junit.jupiter.api.AfterEach;
import org.springframework.transaction.PlatformTransactionManager;

@SpringBootTest
@Import(PostgresContainerConfiguration.class)
class AuditAdapterContractTest extends AuditPortContractTest {

    @Autowired PlatformTransactionManager transactions;
    private RollbackAfterEach tx;

    private static final AtomicInteger COUNTER = new AtomicInteger();

    @Autowired AuditAdapter adapter;
    @Autowired SampleAdapter samples;

    /** Kontrakt zakłada co najmniej dwa wpisy w dzienniku: każde wywołanie dodaje dwie nowe próbki. */
    @Override
    protected AuditPort newPort() {
        if (tx == null) {
            tx = new RollbackAfterEach(transactions);
        }
        tx.begin();
        for (int i = 0; i < 2; i++) {
            samples.add(new NewSample("Próbka do dziennika audytu nr " + COUNTER.incrementAndGet() + ".", null, null,
                    null, null));
        }
        return adapter;
    }

    @AfterEach
    void rollback() {
        if (tx != null) {
            tx.rollback();
        }
    }
}
