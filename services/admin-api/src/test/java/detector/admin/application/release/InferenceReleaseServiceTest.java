package detector.admin.application.release;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.InferenceReleasePort;
import detector.admin.application.port.InferenceReleasePort.ReleaseResult;
import detector.admin.application.port.InferenceReleasePort.SmokeTestFailedException;
import detector.admin.application.port.ReleaseLogPort;
import detector.admin.application.port.ValidationException;
import detector.admin.application.view.ReleaseKind;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Test;

class InferenceReleaseServiceTest {

    private static final ReleaseResult RESULT =
            new ReleaseResult("9", "8", "repo:def5678", "s3://b/models/v1/", Duration.ofSeconds(40));

    private final InferenceReleasePort release = mock(InferenceReleasePort.class);
    private final ReleaseLogPort log = mock(ReleaseLogPort.class);
    private final InferenceReleaseService service = new InferenceReleaseService(release, log, Runnable::run);

    @Test
    void codeReleaseIsRecordedAndFinishedWithAliasChange() {
        when(log.start(ReleaseKind.CODE, "def5678")).thenReturn(5L);
        when(release.releaseCode("def5678")).thenReturn(RESULT);

        assertThat(service.releaseCode("  DEF5678 ")).isEqualTo(5L);

        verify(log).succeed(5L, "8", "9");
        verify(log, never()).fail(anyLong(), anyString());
    }

    @Test
    void configReleaseHasNoTag() {
        when(log.start(ReleaseKind.CONFIG, null)).thenReturn(6L);
        when(release.releaseConfig()).thenReturn(RESULT);

        assertThat(service.releaseConfig()).isEqualTo(6L);

        verify(log).succeed(6L, "8", "9");
    }

    @Test
    void failedProcedureIsRecordedWithItsReason() {
        when(log.start(ReleaseKind.CODE, "def5678")).thenReturn(7L);
        when(release.releaseCode("def5678")).thenThrow(new SmokeTestFailedException("test dymny: 500"));

        service.releaseCode("def5678");

        verify(log).fail(7L, "test dymny: 500");
        verify(log, never()).succeed(anyLong(), any(), any());
    }

    @Test
    void invalidTagsNeverStartARelease() {
        assertThatThrownBy(() -> service.releaseCode(" ")).isInstanceOfSatisfying(ValidationException.class,
                e -> assertThat(e.violations().getFirst().code()).isEqualTo(InferenceReleaseService.REQUIRED));
        assertThatThrownBy(() -> service.releaseCode(null)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.releaseCode("main")).isInstanceOfSatisfying(ValidationException.class,
                e -> assertThat(e.violations().getFirst().code()).isEqualTo(InferenceReleaseService.INVALID_FORMAT));

        verify(log, never()).start(any(), any());
    }

    @Test
    void runningReleaseIsAConflict() {
        when(log.start(ReleaseKind.CONFIG, null))
                .thenThrow(new ConflictException(ConflictException.INVALID_STATE, "Trwa inne wydanie"));

        assertThatThrownBy(service::releaseConfig).isInstanceOf(ConflictException.class);
        verify(release, never()).releaseConfig();
    }

    @Test
    void releaseRejectedByStoppedExecutorIsClosedAsFailed() {
        when(log.start(ReleaseKind.CONFIG, null)).thenReturn(8L);
        var stopped = new InferenceReleaseService(release, log, task -> {
            throw new RejectedExecutionException("stopped");
        });

        stopped.releaseConfig();

        verify(log).fail(8L, "Wydanie nie wystartowało: aplikacja się zatrzymuje");
    }

    @Test
    void interruptedReleasesAreAbandonedAtStartup() {
        when(log.abandonRunning(InferenceReleaseService.INTERRUPTED)).thenReturn(1);

        service.abandonInterrupted();

        verify(log).abandonRunning(InferenceReleaseService.INTERRUPTED);
    }

    @Test
    void historyAndShutdown() {
        when(log.recent(InferenceReleaseService.HISTORY)).thenReturn(List.of());
        ExecutorService executor = Executors.newSingleThreadExecutor();
        var withExecutor = new InferenceReleaseService(release, log, executor);

        assertThat(withExecutor.recent()).isEmpty();
        withExecutor.shutdown();

        assertThat(executor.isShutdown()).isTrue();
    }
}
