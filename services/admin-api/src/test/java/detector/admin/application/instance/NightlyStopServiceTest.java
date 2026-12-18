package detector.admin.application.instance;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.instance.NightlyStopService.Outcome;
import detector.admin.application.port.ExternalServiceException;
import detector.admin.application.port.InstanceControlPort;
import detector.admin.application.port.ReleaseLogPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class NightlyStopServiceTest {

    private static final Instant START = Instant.parse("2026-12-05T17:00:00Z");

    private final MutableClock clock = new MutableClock(START);
    private final StopCounter instance = new StopCounter();

    private NightlyStopService service(Optional<String> active) {
        NightlyStopService service = new NightlyStopService(() -> active, instance, Duration.ofMinutes(60), clock);
        clock.now = START.plus(Duration.ofHours(3));
        return service;
    }

    @Test
    void stopsWhenNothingIsRunning() {
        assertThat(service(Optional.empty()).attempt()).isEqualTo(Outcome.STOP_REQUESTED);
        assertThat(instance.stops.get()).isEqualTo(1);
    }

    @Test
    void defersWhileARunOrPromotionIsActive() {
        assertThat(service(Optional.of("uruchomienie 42 (GENERATE)")).attempt())
                .isEqualTo(Outcome.DEFERRED_ACTIVE_OPERATION);
        assertThat(instance.stops.get()).isZero();
    }

    @Test
    void defersRightAfterTheInstanceWasStarted() {
        NightlyStopService service = new NightlyStopService(Optional::empty, instance, Duration.ofMinutes(60), clock);
        clock.now = START.plus(Duration.ofMinutes(20));

        assertThat(service.attempt()).isEqualTo(Outcome.DEFERRED_RECENT_START);
        assertThat(instance.stops.get()).isZero();
    }

    @Test
    void unknownActivityDoesNotStopTheInstance() {
        NightlyStopService service = new NightlyStopService(() -> {
            throw new IllegalStateException("baza niedostępna");
        }, instance, Duration.ZERO, clock);

        assertThat(service.attempt()).isEqualTo(Outcome.FAILED);
        assertThat(instance.stops.get()).isZero();
    }

    @Test
    void awsFailureIsReportedAndRetriedByTheNextAttempt() {
        instance.failNext = true;
        NightlyStopService service = service(Optional.empty());

        assertThat(service.attempt()).isEqualTo(Outcome.FAILED);
        assertThat(service.attempt()).isEqualTo(Outcome.STOP_REQUESTED);
    }

    @Test
    void scheduleIsRegisteredOnlyWhenEnabled() {
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withUserConfiguration(NightlyStopConfiguration.class)
                .withBean(InstanceControlPort.class, () -> instance)
                .withBean(NoPipelineActivity.class)
                .withBean(ReleaseLogPort.class, () -> org.mockito.Mockito.mock(ReleaseLogPort.class))
                .withPropertyValues("detector.maintenance.nightly-stop.cron=0 0,30 20-23,0-1 * * *",
                        "detector.maintenance.nightly-stop.zone=Europe/Warsaw",
                        "detector.maintenance.nightly-stop.min-uptime=60m");

        runner.run(context -> assertThat(context).doesNotHaveBean(NightlyStopService.class));
        runner.withPropertyValues("detector.maintenance.nightly-stop.enabled=true")
                .run(context -> assertThat(context).hasSingleBean(NightlyStopService.class));
    }

    @Test
    void scheduledEntryPointMakesAnAttempt() {
        service(Optional.empty()).onSchedule();
        assertThat(instance.stops.get()).isEqualTo(1);
    }

    private static final class StopCounter implements InstanceControlPort {
        final AtomicInteger stops = new AtomicInteger();
        boolean failNext;

        @Override
        public void stopSelf() {
            if (failNext) {
                failNext = false;
                throw new ExternalServiceException("RequestLimitExceeded");
            }
            stops.incrementAndGet();
        }
    }

    private static final class MutableClock extends Clock {
        Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
