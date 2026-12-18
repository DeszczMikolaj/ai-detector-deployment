package detector.admin.application.pipeline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.application.port.ConflictException;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.StepCode;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class RunStateMachineTest {

    /** Przejścia z rys. 20 etapu IV wypisane wprost; każda para spoza tej listy musi być zabroniona. */
    private static final Set<String> DIAGRAM = Set.of(
            "QUEUED>VALIDATING", "QUEUED>FAILED", "QUEUED>CANCELLED",
            "VALIDATING>GENERATING", "VALIDATING>FAILED", "VALIDATING>CANCELLED",
            "GENERATING>EXTRACTING", "GENERATING>FAILED", "GENERATING>CANCELLED",
            "EXTRACTING>TRAINING", "EXTRACTING>FAILED", "EXTRACTING>CANCELLED",
            "TRAINING>EVALUATING", "TRAINING>FAILED", "TRAINING>CANCELLED",
            "EVALUATING>AWAITING_DECISION", "EVALUATING>REJECTED", "EVALUATING>FAILED", "EVALUATING>CANCELLED",
            "AWAITING_DECISION>PROMOTING", "AWAITING_DECISION>REJECTED", "AWAITING_DECISION>CANCELLED",
            "PROMOTING>PROMOTED", "PROMOTING>AWAITING_DECISION");

    @Test
    void allowsExactlyTheTransitionsOfTheDiagram() {
        for (RunStatus from : RunStatus.values()) {
            for (RunStatus to : RunStatus.values()) {
                assertThat(RunStateMachine.allows(from, to)).as(from + " → " + to)
                        .isEqualTo(DIAGRAM.contains(from + ">" + to));
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = RunStatus.class, names = {"PROMOTED", "REJECTED", "FAILED", "CANCELLED"})
    void terminalStatesNeverChange(RunStatus terminal) {
        for (RunStatus to : RunStatus.values()) {
            assertThat(RunStateMachine.allows(terminal, to)).isFalse();
        }
    }

    @Test
    void everyActiveStateExceptPromotingCanBeCancelled() {
        var cancellable = EnumSet.noneOf(RunStatus.class);
        for (RunStatus from : RunStatus.values()) {
            if (RunStateMachine.allows(from, RunStatus.CANCELLED)) {
                cancellable.add(from);
            }
        }
        var expected = EnumSet.complementOf(EnumSet.of(RunStatus.PROMOTING, RunStatus.PROMOTED, RunStatus.REJECTED,
                RunStatus.FAILED, RunStatus.CANCELLED));
        assertThat(cancellable).isEqualTo(expected);
    }

    @Test
    void forbiddenTransitionIsAConflict() {
        assertThatCode(() -> RunStateMachine.requireAllowed(7, RunStatus.QUEUED, RunStatus.CANCELLED))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> RunStateMachine.requireAllowed(7, RunStatus.PROMOTING, RunStatus.CANCELLED))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.code()).isEqualTo(ConflictException.INVALID_STATE))
                .hasMessageContaining("#7");
    }

    @Test
    void stepOfStatusFollowsTheStages() {
        assertThat(RunStateMachine.stepOf(RunStatus.QUEUED)).isEmpty();
        assertThat(RunStateMachine.stepOf(RunStatus.VALIDATING)).contains(StepCode.VALIDATE);
        assertThat(RunStateMachine.stepOf(RunStatus.GENERATING)).contains(StepCode.GENERATE);
        assertThat(RunStateMachine.stepOf(RunStatus.EXTRACTING)).contains(StepCode.EXTRACT);
        assertThat(RunStateMachine.stepOf(RunStatus.TRAINING)).contains(StepCode.TRAIN);
        assertThat(RunStateMachine.stepOf(RunStatus.EVALUATING)).contains(StepCode.EVALUATE);
        assertThat(RunStateMachine.stepOf(RunStatus.AWAITING_DECISION)).contains(StepCode.DECIDE);
        assertThat(RunStateMachine.stepOf(RunStatus.PROMOTING)).contains(StepCode.DECIDE);
        for (RunStatus terminal : EnumSet.of(RunStatus.PROMOTED, RunStatus.REJECTED, RunStatus.FAILED,
                RunStatus.CANCELLED)) {
            assertThat(RunStateMachine.stepOf(terminal)).isEmpty();
        }
    }
}
