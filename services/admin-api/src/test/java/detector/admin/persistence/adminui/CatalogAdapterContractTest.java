package detector.admin.persistence.adminui;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.port.CatalogPort;
import detector.admin.application.port.contract.CatalogPortContractTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** Kontrakt {@link CatalogPort} na {@code ml.llm_catalog} (P09) i liczba próbek z {@code core.sample_lineage}. */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
class CatalogAdapterContractTest extends CatalogPortContractTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CatalogAdapter adapter;

    @Autowired
    PlatformTransactionManager transactions;

    private RollbackAfterTest tx;

    private short generator(String family, String version, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO ml.llm_catalog (family, version, quantization, runtime, s3_uri, sha256, size_bytes, license,
                                            hf_revision, active)
                VALUES (?, ?, 'Q4_K_M', 'llama.cpp', ?, ?, 6720000000, 'apache-2.0', ?, ?) RETURNING id""",
                Short.class, family, version, "s3://example-bucket/llm/" + family + "-" + version + ".gguf",
                ModelSeed.sha256(family + version), active ? "c0ffee" : null, active);
    }

    @Override
    protected CatalogPort newPort() {
        if (tx == null) {
            tx = new RollbackAfterTest(transactions);
        }
        tx.begin();
        generator("pllum", "8b-instruct", false);
        generator("bielik", "11b-v2.3-instruct", true);
        return adapter;
    }

    @AfterEach
    void rollback() {
        if (tx != null) {
            tx.rollback();
        }
    }

    @Test
    void entriesAreOrderedAndCarryCatalogFields() {
        var entries = newPort().generators();

        assertThat(entries).extracting(e -> e.family() + "-" + e.version())
                .containsExactly("bielik-11b-v2.3-instruct", "pllum-8b-instruct");
        var bielik = entries.getFirst();
        assertThat(bielik.sha256()).hasSize(64);
        assertThat(bielik.sizeBytes()).isEqualTo(6_720_000_000L);
        assertThat(bielik.hfRevision()).isEqualTo("c0ffee");
        assertThat(bielik.active()).isTrue();
        assertThat(bielik.samplesGenerated()).isZero();
        assertThat(entries.get(1).hfRevision()).isNull();
    }
}
