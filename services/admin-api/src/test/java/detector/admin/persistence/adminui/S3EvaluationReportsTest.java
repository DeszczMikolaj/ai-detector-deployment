package detector.admin.persistence.adminui;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.audit.CurrentActor;
import detector.admin.application.port.ArtifactStorePort;
import detector.admin.application.port.ExternalServiceException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Adres raportu z bazy, odczyt przez port artefaktów, limit rozmiaru i cache po wersji. */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
@Transactional
class S3EvaluationReportsTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    NamedParameterJdbcTemplate named;

    @Autowired
    ModelAdapter models;

    @Autowired
    AuditWriter audit;

    /** Magazyn w pamięci: zapisuje odczytywane klucze, zwraca podaną treść albo błąd S3. */
    static final class Store implements ArtifactStorePort {
        final List<String> reads = new ArrayList<>();
        byte[] content;

        @Override
        public void write(String key, byte[] content, String contentType) {
            throw new UnsupportedOperationException();
        }

        @Override
        public byte[] read(String key) {
            reads.add(key);
            if (content == null) {
                throw new ExternalServiceException("S3 niedostępne");
            }
            return content;
        }
    }

    /** Seed ma raport v3 pod s3://example-bucket/runs/9/report.json; fikstura kontraktu dotyczy v7. */
    private void reportOfV7() {
        new ModelSeed(jdbc, true);
        jdbc.update("UPDATE ml.model_registry SET model_version = 'v7' WHERE model_version = 'v3'");
    }

    @Test
    void readsTheReportByItsStoredAddressOnceAndCachesIt() throws IOException {
        reportOfV7();
        var store = new Store();
        store.content = EvaluationReportReaderTest.fixture("comparison.json");
        var reports = new S3EvaluationReports(named, store, "example-bucket");

        assertThat(reports.details("v7")).hasValueSatisfying(d -> assertThat(d.confusion()).hasSize(2));
        assertThat(reports.details("v7")).isPresent();

        assertThat(store.reads).containsExactly("runs/9/report.json");
        assertThat(reports.details("v1")).as("model bez raportu").isEmpty();
    }

    @Test
    void failuresAreEmptyAndNotCached() throws IOException {
        reportOfV7();
        var store = new Store();
        var reports = new S3EvaluationReports(named, store, "example-bucket");

        assertThat(reports.details("v7")).as("błąd S3").isEmpty();
        store.content = new byte[S3EvaluationReports.MAX_BYTES + 1];
        assertThat(reports.details("v7")).as("za duży plik").isEmpty();
        store.content = "{\"schema_version\":\"1.0\"}".getBytes();
        assertThat(reports.details("v7")).as("niezgodny z kontraktem").isEmpty();
        store.content = EvaluationReportReaderTest.fixture("comparison.json");
        assertThat(reports.details("v7")).as("raport zapisany później").isPresent();
        assertThat(store.reads).hasSize(4);

        var otherBucket = new S3EvaluationReports(named, store, "another-bucket");
        assertThat(otherBucket.details("v7")).as("adres spoza bucketu artefaktów").isEmpty();
        assertThat(store.reads).hasSize(4);
    }

    @Test
    void modelPageGetsTheSectionsFromTheReport() throws IOException {
        reportOfV7();
        var store = new Store();
        store.content = EvaluationReportReaderTest.fixture("comparison.json");
        var reports = new S3EvaluationReports(named, store, "example-bucket");
        var adapter = new ModelAdapter(named, event -> { }, audit, CurrentActor.SYSTEM, reports);

        var report = adapter.detail("v7").evaluation().orElseThrow();

        assertThat(report.calibration().challenger()).hasSize(10);
        assertThat(report.confusion()).hasSize(2);
        assertThat(report.importance()).isNotEmpty();
        assertThat(models.detail("v7").evaluation().orElseThrow().confusion())
                .as("w testach AWS jest wyłączone — sekcje puste, reszta raportu z bazy").isEmpty();
    }
}
