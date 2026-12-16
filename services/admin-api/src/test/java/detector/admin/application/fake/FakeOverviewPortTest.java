package detector.admin.application.fake;

import detector.admin.application.port.OverviewPort;
import detector.admin.application.port.contract.OverviewPortContractTest;

/** Kontrakt {@link OverviewPort} na atrapie z danymi demonstracyjnymi (tick co 2. odczyt). */
class FakeOverviewPortTest extends OverviewPortContractTest {

    @Override
    protected OverviewPort newPort() {
        return new FakeOverviewPort(FakeAdminState.demo(2));
    }
}
