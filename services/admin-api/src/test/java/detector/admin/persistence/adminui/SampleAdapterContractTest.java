package detector.admin.persistence.adminui;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.port.SamplePort;
import detector.admin.application.port.contract.SamplePortContractTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.api.AfterEach;
import org.springframework.transaction.PlatformTransactionManager;

/** {@link SampleAdapter} przechodzi kontrakt portu wspólny z atrapą P03; transakcja testu jest wycofywana ({@link RollbackAfterEach}). */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
class SampleAdapterContractTest extends SamplePortContractTest {

    @Autowired PlatformTransactionManager transactions;
    private RollbackAfterEach tx;

    @Autowired SampleAdapter adapter;
    @Autowired JdbcTemplate jdbc;

    /**
     * Fikstury kontraktu używają domeny „prasa”, której nie ma na tymczasowej liście domen z V8; adapter odrzuca nieznaną
     * domenę, więc test dodaje ją w swojej transakcji.
     */
    static void contractDomain(JdbcTemplate jdbc) {
        jdbc.update("INSERT INTO core.domain (code, label_pl) VALUES ('prasa', 'Prasa') ON CONFLICT DO NOTHING");
    }

    @Override
    protected SamplePort newPort() {
        if (tx == null) {
            tx = new RollbackAfterEach(transactions);
        }
        tx.begin();
        contractDomain(jdbc);
        return adapter;
    }

    @AfterEach
    void rollback() {
        if (tx != null) {
            tx.rollback();
        }
    }
}
