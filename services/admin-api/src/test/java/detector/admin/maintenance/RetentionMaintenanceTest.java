package detector.admin.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

/** Kolejność kroków UC-S2, daty graniczne i obsługa błędów; zapytania na bazie: RetentionStoreTest. */
class RetentionMaintenanceTest {

    private static final Instant NOW = Instant.parse("2027-04-10T23:30:00Z");

    private final RetentionStore store = mock(RetentionStore.class);
    private final RetentionProperties properties =
            new RetentionProperties(true, "0 0 12 * * *", "Europe/Warsaw", 90, 2, 30);
    private final RetentionMaintenance maintenance =
            new RetentionMaintenance(store, properties, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void runsPartitionsThenJobEventsWithDatesFromTheClock() {
        when(store.maintainPartitions(LocalDate.parse("2027-04-10"), 90, 2)).thenReturn(
                new RetentionStore.PartitionResult(2, List.of("created obs.inference_log_y2027m06",
                        "dropped obs.inference_log_y2026m12")));
        when(store.deleteJobEventsBefore(Instant.parse("2027-03-11T23:30:00Z"))).thenReturn(7);

        assertThat(maintenance.runOnce()).isEqualTo(new RetentionMaintenance.Result(2, 2, 7, false));
    }

    @Test
    void scheduledAndStartupRunsDoTheSameWork() {
        when(store.maintainPartitions(any(), anyInt(), anyInt()))
                .thenReturn(new RetentionStore.PartitionResult(0, List.of()));

        maintenance.onApplicationReady();
        maintenance.onSchedule();

        verify(store, org.mockito.Mockito.times(2)).deleteJobEventsBefore(any());
    }

    @Test
    void failedPartitionStepSkipsTheRestUntilTheNextRun() {
        when(store.maintainPartitions(any(), anyInt(), anyInt()))
                .thenThrow(new DataAccessResourceFailureException("connection refused"));

        assertThat(maintenance.runOnce()).isEqualTo(new RetentionMaintenance.Result(0, 0, 0, true));
        verify(store, never()).deleteJobEventsBefore(any());
    }

    @Test
    void failedJobEventStepKeepsThePartitionResult() {
        when(store.maintainPartitions(any(), anyInt(), anyInt()))
                .thenReturn(new RetentionStore.PartitionResult(1, List.of("dropped obs.inference_log_y2026m12")));
        when(store.deleteJobEventsBefore(any())).thenThrow(new DataAccessResourceFailureException("timeout"));

        assertThat(maintenance.runOnce()).isEqualTo(new RetentionMaintenance.Result(1, 1, 0, true));
    }
}
