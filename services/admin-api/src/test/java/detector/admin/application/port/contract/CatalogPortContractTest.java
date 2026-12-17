package detector.admin.application.port.contract;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.port.CatalogPort;
import detector.admin.application.view.LlmCatalogEntry;
import org.junit.jupiter.api.Test;

/** Kontrakt {@link CatalogPort}. */
public abstract class CatalogPortContractTest {

    protected abstract CatalogPort newPort();

    @Test
    void generatorsHaveUniqueIdsAndChecksums() {
        var generators = newPort().generators();

        assertThat(generators).isNotEmpty();
        assertThat(generators).extracting(LlmCatalogEntry::id).doesNotHaveDuplicates();
        assertThat(generators).extracting(LlmCatalogEntry::sha256).allMatch(s -> s.matches("[0-9a-f]{64}"));
    }
}
