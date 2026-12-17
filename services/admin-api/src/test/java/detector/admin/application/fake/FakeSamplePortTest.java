package detector.admin.application.fake;

import detector.admin.application.port.SamplePort;
import detector.admin.application.port.contract.SamplePortContractTest;

/** Kontrakt {@link SamplePort} na atrapie z danymi demonstracyjnymi (tick co 2. odczyt). */
class FakeSamplePortTest extends SamplePortContractTest {

    @Override
    protected SamplePort newPort() {
        return new FakeSamplePort(FakeAdminState.demo(2));
    }
}
