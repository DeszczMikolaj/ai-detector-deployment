package detector.admin.application.port.contract;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.port.OverviewPort;
import org.junit.jupiter.api.Test;

/** Kontrakt {@link OverviewPort}: wersja stanu i 204 bez zmian; drift poza prototypem (U-17). */
public abstract class OverviewPortContractTest {

    protected abstract OverviewPort newPort();

    @Test
    void overviewIsVersionedAndEmptyWhenUnchanged() {
        var port = newPort();

        var overview = port.overview(0).orElseThrow();

        assertThat(overview.version()).isPositive();
        assertThat(port.overview(overview.version())).isEmpty();
        assertThat(port.overview(overview.version() - 1)).isPresent();
    }

    @Test
    void driftWeeksAreEmptyInThePrototype() {
        var overview = newPort().overview(0).orElseThrow();

        assertThat(overview.week()).isEmpty();
        assertThat(overview.previousWeek()).isEmpty();
    }
}
