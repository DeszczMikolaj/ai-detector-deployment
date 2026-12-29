package detector.admin.application.fake;

import detector.admin.application.port.ModelPort;
import detector.admin.application.port.contract.ModelPortContractTest;
import detector.admin.application.view.ModelStatus;

/** Kontrakt {@link ModelPort} na atrapie z danymi demonstracyjnymi (tick co 2. odczyt). */
class FakeModelPortTest extends ModelPortContractTest {

    @Override
    protected ModelPort newPort() {
        var state = FakeAdminState.demo(2);
        state.models.put("v3", new FakeModel("v3", ModelStatus.CHALLENGER, state.now(), null,
                FakeDemoData.report("v2", "v3", true)));
        return new FakeModelPort(state);
    }
}
