package detector.admin.application.port.contract;

import static detector.admin.application.port.contract.ContractAssertions.assertInvalid;
import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.port.AuditFilter;
import detector.admin.application.port.AuditPort;
import detector.admin.application.port.Pageable;
import detector.admin.application.view.AuditEntry;
import java.time.LocalDate;
import java.util.Comparator;
import org.junit.jupiter.api.Test;

/** Kontrakt {@link AuditPort}. Wymaga co najmniej dwóch wpisów w dzienniku. */
public abstract class AuditPortContractTest {

    protected abstract AuditPort newPort();

    @Test
    void newestEntriesFirstByDefault() {
        var page = newPort().audit(AuditFilter.all(), new Pageable(0, 100, "at,desc"));

        assertThat(page.items()).hasSizeGreaterThanOrEqualTo(2);
        assertThat(page.items()).extracting(AuditEntry::at).isSortedAccordingTo(Comparator.reverseOrder());
        assertThat(page.total()).isEqualTo(page.items().size());
    }

    @Test
    void filtersByActionAndDateRange() {
        var port = newPort();
        String action = port.audit(AuditFilter.all(), Pageable.first("at")).items().getFirst().action();

        var filtered = port.audit(new AuditFilter(null, action, null, null), Pageable.first("at"));
        assertThat(filtered.items()).isNotEmpty().extracting(AuditEntry::action).containsOnly(action);

        var future = LocalDate.of(2999, 1, 1);
        assertThat(port.audit(new AuditFilter(null, null, future, future), Pageable.first("at")).items()).isEmpty();
    }

    @Test
    void rejectsUnknownSort() {
        assertInvalid(() -> newPort().audit(AuditFilter.all(), Pageable.first("actor")), "sort", "NOT_ALLOWED");
    }
}
