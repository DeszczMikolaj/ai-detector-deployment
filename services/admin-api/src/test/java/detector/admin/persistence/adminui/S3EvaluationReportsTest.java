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

    /**
     * Seed ma raport v3 pod s3://example-bucket/runs/9/report.json; fikstura kontraktu dotyczy v7. Raport dostaje adres
     * z kontraktu i skrót podanej treści.
     */
    private void reportOfV7(byte[] content) {
        new ModelSeed(jdbc, true);
        jdbc.update("UPDATE ml.model_registry SET model_version = 'v7' WHERE model_version = 'v3'");
        jdbc.update("UPDATE ml.evaluation_report SET report_s3_uri = 's3://example-bucket/runs/9/evaluate/report.json',"
                + " report_sha256 = ?", S3EvaluationReports.sha256(content));
    }

    private static byte[] comparison() throws IOException {
        return EvaluationReportReaderTest.fixture("comparison.json");
    }

    @Test
    void readsTheReportByItsStoredAddressOnceAndCachesIt() throws IOException {
        reportOfV7(comparison());
        var store = new Store();
        store.content = comparison();
        var reports = new S3EvaluationReports(named, store, "example-bucket");

        assertThat(reports.details("v7")).hasValueSatisfying(d -> assertThat(d.confusion()).hasSize(2));
        assertThat(reports.details("v7")).isPresent();

        assertThat(store.reads).containsExactly("runs/9/evaluate/report.json");
        assertThat(reports.details("v1")).as("model bez raportu").isEmpty();
    }

    @Test
    void failuresAreEmptyAndNotCached() throws IOException {
        byte[] invalid = "{\"schema_version\":\"1.0\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        reportOfV7(invalid);
        var store = new Store();
        var reports = new S3EvaluationReports(named, store, "example-bucket");

        assertThat(reports.details("v7")).as("błąd S3").isEmpty();
        store.content = new byte[S3EvaluationReports.MAX_BYTES + 1];
        assertThat(reports.details("v7")).as("za duży plik").isEmpty();
        store.content = comparison();
        assertThat(reports.details("v7")).as("treść inna niż skrót w bazie").isEmpty();
        store.content = invalid;
        assertThat(reports.details("v7")).as("skrót się zgadza, treść niezgodna z kontraktem").isEmpty();
        assertThat(store.reads).hasSize(4);

        var otherBucket = new S3EvaluationReports(named, store, "another-bucket");
        assertThat(otherBucket.details("v7")).as("adres spoza bucketu artefaktów").isEmpty();
        jdbc.update("UPDATE ml.evaluation_report SET report_s3_uri = 's3://example-bucket/models/v7/report.json'");
        assertThat(reports.details("v7")).as("klucz spoza kontraktu").isEmpty();
        assertThat(store.reads).hasSize(4);
    }

    @Test
    void aNewerReportOfTheSameModelIsNotHiddenByTheCache() throws IOException {
        reportOfV7(comparison());
        var store = new Store();
        store.content = comparison();
        var reports = new S3EvaluationReports(named, store, "example-bucket");
        assertThat(reports.details("v7")).isPresent();

        byte[] newer = new String(comparison(), java.nio.charset.StandardCharsets.UTF_8)
                .replace("\"tp\": 1581", "\"tp\": 1590").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        jdbc.update("UPDATE ml.evaluation_report SET report_sha256 = ?", S3EvaluationReports.sha256(newer));
        store.content = newer;

        assertThat(reports.details("v7")).hasValueSatisfying(d -> assertThat(d.confusion().get(1).tp()).isEqualTo(1590));
        assertThat(store.reads).hasSize(2);
    }

    @Test
    void modelPageGetsTheSectionsFromTheReport() throws IOException {
        reportOfV7(comparison());
        var store = new Store();
        store.content = comparison();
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
