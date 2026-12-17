package detector.admin.application.fake;

import detector.admin.application.port.RunPort;
import detector.admin.application.port.contract.RunPortContractTest;

/** Kontrakt {@link RunPort} na atrapie z danymi demonstracyjnymi (tick co 2. odczyt). */
class FakeRunPortTest extends RunPortContractTest {

    @Override
    protected RunPort newPort() {
        return new FakeRunPort(FakeAdminState.demo(2));
    }
}
