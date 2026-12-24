package detector.admin.maintenance;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * UC-S2 „Retencja logów” (etap IV, tab. 6, rys. 25): przy starcie instancji i raz na dobę w czasie jej pracy
 * (ADR-0024). Kroki: agregaty tygodniowe dla usuwanych partycji, partycje na {@code partitionMonthsAhead} miesięcy
 * do przodu i usunięcie partycji starszych niż {@code logRetentionDays}, potem usunięcie {@code ml.job_event}
 * starszych niż {@code jobEventRetentionDays}. Każdy krok jest idempotentny, więc błąd kończy się wpisem w logu,
 * a następny przebieg (start albo kolejny dzień) nadrabia zaległości.
 *
 * <p>Agregaty liczymy tylko przed usunięciem partycji: monitoring dryfu jest poza prototypem (U-17), a tabela
 * {@code obs.drift_weekly_summary} zachowuje podsumowanie usuwanych danych. {@code feature_psi} zostaje puste.
 */
public class RetentionMaintenance {

    /** Wynik przebiegu — dla testów i logu. */
    public record Result(int weeksAggregated, int partitionChanges, int jobEventsDeleted, boolean failed) {
    }

    private static final Logger log = LoggerFactory.getLogger(RetentionMaintenance.class);

    private final RetentionStore store;
    private final RetentionProperties properties;
    private final Clock clock;

    public RetentionMaintenance(RetentionStore store, RetentionProperties properties) {
        this(store, properties, Clock.systemUTC());
    }

    RetentionMaintenance(RetentionStore store, RetentionProperties properties, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        runOnce();
    }

    @Scheduled(cron = "${detector.maintenance.retention.cron}", zone = "${detector.maintenance.retention.zone}")
    public void onSchedule() {
        runOnce();
    }

    public Result runOnce() {
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        RetentionStore.PartitionResult partitions;
        try {
            partitions = store.maintainPartitions(today, properties.logRetentionDays(),
                    properties.partitionMonthsAhead());
        } catch (DataAccessException e) {
            log.atError().addKeyValue("event", "retention_failed").addKeyValue("step", "partitions")
                    .log("Retencja logu ocen nieudana, ponowienie przy następnym przebiegu: {}", e.getMessage());
            return new Result(0, 0, 0, true);
        }
        int deleted;
        try {
            deleted = store.deleteJobEventsBefore(
                    clock.instant().minus(Duration.ofDays(properties.jobEventRetentionDays())));
        } catch (DataAccessException e) {
            log.atError().addKeyValue("event", "retention_failed").addKeyValue("step", "job_events")
                    .log("Retencja zdarzeń jobów nieudana, ponowienie przy następnym przebiegu: {}", e.getMessage());
            return new Result(partitions.weeksAggregated(), partitions.changes().size(), 0, true);
        }
        log.atInfo().addKeyValue("event", "retention_done")
                .addKeyValue("weeks_aggregated", partitions.weeksAggregated())
                .addKeyValue("partition_changes", String.join(", ", partitions.changes()))
                .addKeyValue("job_events_deleted", deleted)
                .log("Retencja: {} nowych agregatów, partycje: {}, usunięte zdarzenia jobów: {}",
                        partitions.weeksAggregated(), partitions.changes(), deleted);
        return new Result(partitions.weeksAggregated(), partitions.changes().size(), deleted, false);
    }
}
