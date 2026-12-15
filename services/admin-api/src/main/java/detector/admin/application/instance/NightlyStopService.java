package detector.admin.application.instance;

import detector.admin.application.port.ExternalServiceException;
import detector.admin.application.port.InstanceControlPort;
import detector.admin.application.port.PipelineActivityPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Zatrzymanie instancji panelu wieczorem (U-29, ADR-0024): tylko gdy nie trwa uruchomienie douczania ani promocja;
 * inaczej ponowienie przy kolejnej próbie z harmonogramu (co 30 min). Bezwarunkowy bezpiecznik o 02:00 to
 * EventBridge Scheduler poza instancją ({@code admin_ec2.tf}).
 */
public class NightlyStopService {

    /** Wynik jednej próby — dla testów i logu. */
    public enum Outcome {
        STOP_REQUESTED,
        DEFERRED_ACTIVE_OPERATION,
        DEFERRED_RECENT_START,
        FAILED
    }

    private static final Logger log = LoggerFactory.getLogger(NightlyStopService.class);

    private final PipelineActivityPort activity;
    private final InstanceControlPort instance;
    private final Duration minUptime;
    private final Clock clock;
    private final Instant startedAt;

    public NightlyStopService(PipelineActivityPort activity, InstanceControlPort instance,
                              NightlyStopProperties properties) {
        this(activity, instance, properties.minUptime(), Clock.systemUTC());
    }

    NightlyStopService(PipelineActivityPort activity, InstanceControlPort instance, Duration minUptime, Clock clock) {
        this.activity = activity;
        this.instance = instance;
        this.minUptime = minUptime;
        this.clock = clock;
        this.startedAt = clock.instant();
    }

    @Scheduled(cron = "${detector.maintenance.nightly-stop.cron}", zone = "${detector.maintenance.nightly-stop.zone}")
    public void onSchedule() {
        attempt();
    }

    public Outcome attempt() {
        Duration uptime = Duration.between(startedAt, clock.instant());
        if (uptime.compareTo(minUptime) < 0) {
            log.atInfo().addKeyValue("event", "instance_stop_deferred").addKeyValue("reason", "recent_start")
                    .addKeyValue("uptime_s", uptime.toSeconds())
                    .log("Instancja działa od {} min — zatrzymanie przy kolejnej próbie", uptime.toMinutes());
            return Outcome.DEFERRED_RECENT_START;
        }
        Optional<String> active;
        try {
            active = activity.activeOperation();
        } catch (RuntimeException e) {
            // Nie wiemy, czy coś trwa — bezpieczniej nie zatrzymywać; kolejna próba za 30 min, bezpiecznik o 02:00.
            log.atError().addKeyValue("event", "instance_stop_failed").addKeyValue("reason", "activity_unknown")
                    .log("Nie sprawdzono trwających operacji: {}", e.getMessage());
            return Outcome.FAILED;
        }
        if (active.isPresent()) {
            log.atInfo().addKeyValue("event", "instance_stop_deferred").addKeyValue("reason", "active_operation")
                    .addKeyValue("operation", active.get())
                    .log("Trwa {} — zatrzymanie przy kolejnej próbie", active.get());
            return Outcome.DEFERRED_ACTIVE_OPERATION;
        }
        try {
            instance.stopSelf();
        } catch (ExternalServiceException e) {
            log.atError().addKeyValue("event", "instance_stop_failed").addKeyValue("reason", "aws")
                    .log("Nie udało się zlecić zatrzymania instancji: {}", e.getMessage());
            return Outcome.FAILED;
        }
        log.atInfo().addKeyValue("event", "instance_stop_requested").log("Zlecono zatrzymanie instancji panelu");
        return Outcome.STOP_REQUESTED;
    }
}
