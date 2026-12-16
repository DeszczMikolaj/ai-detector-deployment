package detector.admin.application.fake;

import detector.admin.application.port.CatalogPort;
import detector.admin.application.view.LlmCatalogEntry;
import java.util.List;

/** Atrapa {@link CatalogPort}: generatory z danych demonstracyjnych. */
final class FakeCatalogPort implements CatalogPort {

    private final FakeAdminState state;

    FakeCatalogPort(FakeAdminState state) {
        this.state = state;
    }

    @Override
    public List<LlmCatalogEntry> generators() {
        synchronized (state) {
            return List.copyOf(state.catalog);
        }
    }
}
