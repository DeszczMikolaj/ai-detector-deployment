package detector.admin.application.fake;

import detector.admin.application.port.AuditPort;
import detector.admin.application.port.contract.AuditPortContractTest;

/** Kontrakt {@link AuditPort} na atrapie z danymi demonstracyjnymi (tick co 2. odczyt). */
class FakeAuditPortTest extends AuditPortContractTest {

    @Override
    protected AuditPort newPort() {
        return new FakeAuditPort(FakeAdminState.demo(2));
    }
}
