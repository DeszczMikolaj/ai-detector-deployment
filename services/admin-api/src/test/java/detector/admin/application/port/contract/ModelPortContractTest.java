package detector.admin.application.port.contract;

import static detector.admin.application.port.contract.ContractAssertions.assertConflict;
import static detector.admin.application.port.contract.ContractAssertions.assertInvalid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.ModelPort;
import detector.admin.application.port.NotFoundException;
import detector.admin.application.view.ModelRow;
import detector.admin.application.view.ModelStatus;
import detector.admin.application.view.PromotionKind;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Kontrakt {@link ModelPort}. Wymaga rejestru z championem, zarchiwizowanym byłym championem (cel przywrócenia) i
 * promowalnym challengerem.
 */
public abstract class ModelPortContractTest {

    protected ModelPort port;

    protected abstract ModelPort newPort();

    @BeforeEach
    void setUp() {
        port = newPort();
    }

    private String champion() {
        return port.list().stream().filter(m -> m.status() == ModelStatus.CHAMPION).map(ModelRow::version)
                .findFirst().orElseThrow();
    }

    private String rollbackTarget() {
        return port.list().stream().map(ModelRow::version).filter(v -> port.detail(v).rollbackTarget())
                .findFirst().orElseThrow();
    }

    @Test
    void registerHasExactlyOneChampion() {
        assertThat(port.list()).filteredOn(m -> m.status() == ModelStatus.CHAMPION).hasSize(1);
        assertThat(port.detail(champion()).promotable()).isFalse();
    }

    @Test
    void unknownModelOrPromotionIsNotFound() {
        assertThatThrownBy(() -> port.detail("nie-ma")).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> port.promotion(-1)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> port.promote("nie-ma", champion(), "nie-ma", UUID.randomUUID()))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void promoteChecksConfirmationThenChampionThenPromotability() {
        String champion = champion();
        String target = rollbackTarget();

        assertInvalid(() -> port.promote(target, champion, target + "x", UUID.randomUUID()),
                "confirmVersion", "MISMATCH");
        assertConflict(() -> port.promote(target, "nie-champion", target, UUID.randomUUID()),
                ConflictException.CHAMPION_CHANGED);
        assertConflict(() -> port.promote(champion, champion, champion, UUID.randomUUID()),
                ConflictException.INVALID_STATE);
    }

    @Test
    void rollbackStartsAProcedureIdempotently() {
        String champion = champion();
        String target = rollbackTarget();
        UUID key = UUID.randomUUID();

        long id = port.rollback(target, key);

        assertThat(port.rollback(target, key)).isEqualTo(id);
        var status = port.promotion(id);
        assertThat(status.kind()).isEqualTo(PromotionKind.ROLLBACK);
        assertThat(status.fromVersion()).isEqualTo(champion);
        assertThat(status.toVersion()).isEqualTo(target);
        assertThat(status.finishedAt().isPresent()).isEqualTo(status.terminal());
        assertConflict(() -> port.rollback(champion, key), ConflictException.IDEMPOTENCY_KEY_REUSED);
    }

    @Test
    void secondProcedureWhileOneRunsIsAConflict() {
        String target = rollbackTarget();
        port.rollback(target, UUID.randomUUID());

        assertThat(port.detail(target).rollbackTarget()).as("przycisk nieaktywny w trakcie procedury").isFalse();
        assertConflict(() -> port.rollback(target, UUID.randomUUID()), ConflictException.INVALID_STATE);
    }

    @Test
    void rollbackToChampionIsAConflict() {
        String champion = champion();

        assertConflict(() -> port.rollback(champion, UUID.randomUUID()), ConflictException.INVALID_STATE);
    }

    @Test
    void challengerCannotBeRejectedWhileItIsBeingPromoted() {
        String challenger = port.list().stream().map(ModelRow::version).filter(v -> port.detail(v).promotable())
                .findFirst().orElseThrow();
        long promotion = port.promote(challenger, champion(), challenger, UUID.randomUUID());

        assertConflict(() -> port.reject(challenger, "gorszy", UUID.randomUUID()), ConflictException.INVALID_STATE);

        assertThat(port.detail(challenger).model().status()).isEqualTo(ModelStatus.CHALLENGER);
        assertThat(port.promotion(promotion).toVersion()).isEqualTo(challenger);
    }

    @Test
    void rejectRequiresReasonAndChallenger() {
        String champion = champion();

        assertInvalid(() -> port.reject(champion, " ", UUID.randomUUID()), "reason", "REQUIRED");
        assertConflict(() -> port.reject(champion, "gorszy", UUID.randomUUID()), ConflictException.INVALID_STATE);
        assertThatThrownBy(() -> port.reject("nie-ma", "x", UUID.randomUUID())).isInstanceOf(NotFoundException.class);
    }
}
