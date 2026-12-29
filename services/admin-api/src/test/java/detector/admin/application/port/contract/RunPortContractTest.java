package detector.admin.application.port.contract;

import static detector.admin.application.port.contract.ContractAssertions.assertConflict;
import static detector.admin.application.port.contract.ContractAssertions.assertInvalid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.JobFilter;
import detector.admin.application.port.JobQueue;
import detector.admin.application.port.NotFoundException;
import detector.admin.application.port.RunPort;
import detector.admin.application.port.StartRun;
import detector.admin.application.view.NewRunForm;
import detector.admin.application.view.Precondition;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.RunStatusView;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Kontrakt {@link RunPort}. Wymaga stanu, w którym można wystartować uruchomienie: warunki startu spełnione, co
 * najmniej jeden generator i szablon, brak aktywnego uruchomienia.
 */
public abstract class RunPortContractTest {

    protected RunPort port;

    protected abstract RunPort newPort();

    @BeforeEach
    void setUp() {
        port = newPort();
    }

    protected StartRun validCommand(NewRunForm form) {
        var template = form.templates().getFirst();
        return new StartRun(form.generators().getFirst().id(), template.id(), template.version(), JobQueue.SPOT);
    }

    @Test
    void formOffersGeneratorsTemplatesAndFreshKey() {
        var form = port.newRunForm();

        assertThat(form.canStart()).isTrue();
        assertThat(form.preconditions()).extracting(Precondition::code)
                .containsExactly("SAMPLES", "NO_ACTIVE_RUN", "TEST_SET", "GENERATOR", "TEMPLATE");
        assertThat(form.generators()).isNotEmpty();
        assertThat(form.templates()).isNotEmpty();
        assertThat(UUID.fromString(form.idempotencyKey())).isNotNull();
        assertThat(port.newRunForm().idempotencyKey()).isNotEqualTo(form.idempotencyKey());
    }

    @Test
    void startIsIdempotentForTheSameKeyAndCommand() {
        var command = validCommand(port.newRunForm());
        var key = UUID.fromString(port.newRunForm().idempotencyKey());

        long id = port.start(command, key);

        assertThat(port.start(command, key)).isEqualTo(id);
        var other = new StartRun(command.generatorId(), command.templateId(), command.templateVersion(),
                JobQueue.ONDEMAND);
        assertConflict(() -> port.start(other, key), ConflictException.IDEMPOTENCY_KEY_REUSED);
    }

    @Test
    void onlyOneActiveRunAtATime() {
        var command = validCommand(port.newRunForm());
        port.start(command, UUID.randomUUID());

        assertConflict(() -> port.start(command, UUID.randomUUID()), ConflictException.RUN_ACTIVE);
        assertThat(port.newRunForm().canStart()).isFalse();
    }

    @Test
    void startRejectsUnknownGeneratorOrTemplate() {
        var command = validCommand(port.newRunForm());

        assertInvalid(() -> port.start(new StartRun(-1, command.templateId(), command.templateVersion(),
                JobQueue.SPOT), UUID.randomUUID()), "generatorId", "NOT_FOUND");
        assertInvalid(() -> port.start(new StartRun(command.generatorId(), "nie-ma-takiego", 1, JobQueue.SPOT),
                UUID.randomUUID()), "templateId", "NOT_FOUND");

        // Zły generator jest błędem pola także wtedy, gdy start i tak byłby konfliktem.
        port.start(command, UUID.randomUUID());
        assertInvalid(() -> port.start(new StartRun(-1, command.templateId(), command.templateVersion(),
                JobQueue.SPOT), UUID.randomUUID()), "generatorId", "NOT_FOUND");
    }

    @Test
    void statusOfNewRunIsActiveAndVersioned() {
        long id = port.start(validCommand(port.newRunForm()), UUID.randomUUID());

        RunStatusView view = port.status(id, 0).orElseThrow();
        assertThat(view.id()).isEqualTo(id);
        assertThat(view.status().active()).isTrue();
        assertThat(view.terminal()).isFalse();
        assertThat(view.version()).isPositive();
        assertThat(view.steps()).isNotEmpty();
    }

    @Test
    void pollingNeverReturnsAStaleVersionAndAnswersNoChangeWithEmpty() {
        long id = port.start(validCommand(port.newRunForm()), UUID.randomUUID());
        long since = 0;
        int unchanged = 0;

        for (int i = 0; i < 6; i++) {
            Optional<RunStatusView> view = port.status(id, since);
            if (view.isEmpty()) {
                unchanged++;
            } else {
                assertThat(view.get().version()).isGreaterThan(since);
                since = view.get().version();
            }
        }
        assertThat(unchanged).as("co najmniej jedna odpowiedź 204").isPositive();
    }

    @Test
    void unknownRunIsNotFound() {
        assertThatThrownBy(() -> port.status(-1, 0)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> port.cancel(-1)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> port.retryFailedChunks(-1)).isInstanceOf(NotFoundException.class);
    }

    /** Zmiana stanu poleceniem też podnosi wersję: polling z poprzednią wersją dostaje nowy widok, z bieżącą — nic. */
    @Test
    void cancelRaisesTheStateVersion() {
        long id = port.start(validCommand(port.newRunForm()), UUID.randomUUID());
        long before = port.status(id, 0).orElseThrow().version();

        port.cancel(id);

        var after = port.status(id, before).orElseThrow();
        assertThat(after.version()).isGreaterThan(before);
        assertThat(port.status(id, after.version())).isEmpty();
    }

    @Test
    void cancelEndsTheRunOnce() {
        long id = port.start(validCommand(port.newRunForm()), UUID.randomUUID());

        port.cancel(id);

        var view = port.status(id, 0).orElseThrow();
        assertThat(view.status()).isEqualTo(RunStatus.CANCELLED);
        assertThat(view.terminal()).isTrue();
        assertConflict(() -> port.cancel(id), ConflictException.INVALID_STATE);
        assertThat(port.newRunForm().canStart()).isTrue();
    }

    @Test
    void retryWithoutFailedChunksIsAConflict() {
        long id = port.start(validCommand(port.newRunForm()), UUID.randomUUID());

        assertConflict(() -> port.retryFailedChunks(id), ConflictException.INVALID_STATE);
    }

    @Test
    void jobsCanBeListedForAllRunsAndOneRun() {
        long id = port.start(validCommand(port.newRunForm()), UUID.randomUUID());

        assertThat(port.jobs(JobFilter.all())).isNotNull();
        assertThat(port.jobs(JobFilter.ofRun(id))).isNotNull();
        assertThat(port.jobs(JobFilter.ofRun(-1))).isEmpty();
    }
}
