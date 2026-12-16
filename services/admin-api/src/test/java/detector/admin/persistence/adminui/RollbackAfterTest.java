package detector.admin.persistence.adminui;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Transakcja wycofywana po teście dla abstrakcyjnych testów kontraktów (P03). Ich metody testowe są zadeklarowane w
 * klasie bazowej bez {@code @Transactional}, więc Spring nie otwiera dla nich transakcji testu, a port powstaje w
 * {@code @BeforeEach} klasy bazowej. {@link #begin()} w {@code newPort()} otwiera transakcję przed wstawieniem danych,
 * {@link #rollback()} w {@code @AfterEach} podklasy ją wycofuje — dane i wpisy audytu nie przeciekają między testami.
 */
final class RollbackAfterTest {

    private final PlatformTransactionManager transactions;
    private TransactionStatus status;

    RollbackAfterTest(PlatformTransactionManager transactions) {
        this.transactions = transactions;
    }

    /** Otwiera transakcję, jeśli żadna nie trwa (np. test własny podklasy ma już transakcję testu). */
    void begin() {
        if (status == null && !TransactionSynchronizationManager.isActualTransactionActive()) {
            status = transactions.getTransaction(new DefaultTransactionDefinition());
        }
    }

    void rollback() {
        if (status != null) {
            transactions.rollback(status);
            status = null;
        }
    }
}
