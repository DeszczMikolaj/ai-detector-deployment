package detector.admin.application.fake;

import detector.admin.application.port.CatalogPort;
import detector.admin.application.port.contract.CatalogPortContractTest;

/** Kontrakt {@link CatalogPort} na atrapie z danymi demonstracyjnymi (tick co 2. odczyt). */
class FakeCatalogPortTest extends CatalogPortContractTest {

    @Override
    protected CatalogPort newPort() {
        return new FakeCatalogPort(FakeAdminState.demo(2));
    }
}
