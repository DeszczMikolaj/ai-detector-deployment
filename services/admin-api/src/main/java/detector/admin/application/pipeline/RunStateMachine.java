package detector.admin.application.pipeline;

import detector.admin.application.port.ConflictException;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.StepCode;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Maszyna stanów uruchomienia douczania (etap IV, rys. 20; {@code ml.pipeline_run.status}). Jedyne miejsce, które
 * rozstrzyga, czy zmiana stanu jest dozwolona (P2).
 *
 * <ul>
 *   <li>Etapy w AWS Batch (od {@code QUEUED} do {@code EVALUATING}) idą tylko naprzód, a każdy może skończyć się
 *       błędem ({@code FAILED}: błąd etapu, {@code TIMEOUT}, {@code BELOW_THRESHOLD}, {@code GENERATION_INCOMPLETE},
 *       {@code SCHEMA_GATE}) albo anulowaniem ({@code CANCELLED}).</li>
 *   <li>{@code EVALUATING} kończy się oczekiwaniem na decyzję ({@code promotable = true}) albo odrzuceniem
 *       challengera ({@code REJECTED}, scenariusz 7a UC-S1).</li>
 *   <li>Z {@code AWAITING_DECISION} administrator promuje, odrzuca albo anuluje; {@code PROMOTING} nie da się
 *       anulować, a błąd kroku promocji wraca do {@code AWAITING_DECISION} z aliasem bez zmian.</li>
 *   <li>Stany końcowe ({@link RunStatus#terminal()}) się nie zmieniają.</li>
 * </ul>
 */
public final class RunStateMachine {

    private static final Map<RunStatus, Set<RunStatus>> NEXT = new EnumMap<>(RunStatus.class);

    static {
        NEXT.put(RunStatus.QUEUED, EnumSet.of(RunStatus.VALIDATING, RunStatus.FAILED, RunStatus.CANCELLED));
        NEXT.put(RunStatus.VALIDATING, EnumSet.of(RunStatus.GENERATING, RunStatus.FAILED, RunStatus.CANCELLED));
        NEXT.put(RunStatus.GENERATING, EnumSet.of(RunStatus.EXTRACTING, RunStatus.FAILED, RunStatus.CANCELLED));
        NEXT.put(RunStatus.EXTRACTING, EnumSet.of(RunStatus.TRAINING, RunStatus.FAILED, RunStatus.CANCELLED));
        NEXT.put(RunStatus.TRAINING, EnumSet.of(RunStatus.EVALUATING, RunStatus.FAILED, RunStatus.CANCELLED));
        NEXT.put(RunStatus.EVALUATING, EnumSet.of(RunStatus.AWAITING_DECISION, RunStatus.REJECTED, RunStatus.FAILED,
                RunStatus.CANCELLED));
        NEXT.put(RunStatus.AWAITING_DECISION, EnumSet.of(RunStatus.PROMOTING, RunStatus.REJECTED,
                RunStatus.CANCELLED));
        NEXT.put(RunStatus.PROMOTING, EnumSet.of(RunStatus.PROMOTED, RunStatus.AWAITING_DECISION));
        for (RunStatus status : RunStatus.values()) {
            NEXT.putIfAbsent(status, EnumSet.noneOf(RunStatus.class));
        }
    }

    private RunStateMachine() {
    }

    /** {@code true}, gdy przejście {@code from → to} jest na diagramie stanów. */
    public static boolean allows(RunStatus from, RunStatus to) {
        return NEXT.get(from).contains(to);
    }

    /**
     * Sprawdza przejście wywołane przez administratora.
     *
     * @throws ConflictException przejście niedozwolone w bieżącym stanie ({@link ConflictException#INVALID_STATE})
     */
    public static void requireAllowed(long runId, RunStatus from, RunStatus to) {
        if (!allows(from, to)) {
            throw new ConflictException(ConflictException.INVALID_STATE,
                    "Uruchomienie #" + runId + " w stanie " + from + " nie może przejść do " + to);
        }
    }

    /** Krok widoczny w panelu dla stanu; {@code QUEUED} i stany końcowe nie mają bieżącego kroku. */
    public static Optional<StepCode> stepOf(RunStatus status) {
        return Optional.ofNullable(switch (status) {
            case VALIDATING -> StepCode.VALIDATE;
            case GENERATING -> StepCode.GENERATE;
            case EXTRACTING -> StepCode.EXTRACT;
            case TRAINING -> StepCode.TRAIN;
            case EVALUATING -> StepCode.EVALUATE;
            case AWAITING_DECISION, PROMOTING -> StepCode.DECIDE;
            case QUEUED, PROMOTED, REJECTED, FAILED, CANCELLED -> null;
        });
    }
}
