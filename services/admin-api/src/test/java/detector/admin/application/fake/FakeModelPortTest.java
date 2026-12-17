package detector.admin.application.fake;

import detector.admin.application.port.ModelPort;
import detector.admin.application.port.contract.ModelPortContractTest;

/** Kontrakt {@link ModelPort} na atrapie z danymi demonstracyjnymi (tick co 2. odczyt). */
class FakeModelPortTest extends ModelPortContractTest {

    @Override
    protected ModelPort newPort() {
        return new FakeModelPort(FakeAdminState.demo(2));
    }
}
