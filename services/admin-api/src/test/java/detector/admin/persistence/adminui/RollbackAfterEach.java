package detector.admin.persistence.adminui;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

/**
 * Transakcja testu otwierana ręcznie i wycofywana po teście. Potrzebna w podklasach testów kontraktu P03: ich metody
 * są zadeklarowane w klasie abstrakcyjnej bez {@code @Transactional}, a Spring szuka adnotacji w klasie deklarującej
 * metodę, więc {@code @Transactional} na podklasie nie działa i adaptery zatwierdzałyby zapisy.
 */
final class RollbackAfterEach {

    private final PlatformTransactionManager manager;
    private TransactionStatus status;

    RollbackAfterEach(PlatformTransactionManager manager) {
        this.manager = manager;
    }

    /** Otwiera transakcję, jeśli jeszcze nie jest otwarta (port może być pobierany kilka razy w teście). */
    void begin() {
        if (status == null) {
            status = manager.getTransaction(new DefaultTransactionDefinition());
        }
    }

    void rollback() {
        if (status != null) {
            manager.rollback(status);
            status = null;
        }
    }
}
