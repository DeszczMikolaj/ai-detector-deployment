package detector.admin.application.fake;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.ModelPort;
import detector.admin.application.port.ValidationException;
import detector.admin.application.view.ModelDetail;
import detector.admin.application.view.ModelRow;
import detector.admin.application.view.ModelStatus;
import detector.admin.application.view.PromotionKind;
import detector.admin.application.view.PromotionStatus;
import detector.admin.application.view.PromotionStatusView;
import detector.admin.application.view.RunStatus;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Atrapa {@link ModelPort}. Procedura wydania jest {@code RUNNING} przez {@link FakePromotion#RUNNING_TICKS} ticków
 * (tick = co {@code runTickEvery}-ty odczyt {@link #promotion}), potem kończy się {@code DONE}. Model z ustawionym
 * {@link FakeModel#smokeTestFailure} (w danych demo: v1) kończy przywrócenie {@code FAILED} z komunikatem, a champion
 * zostaje bez zmian. Kroków pośrednich nie ma (review PR #61, 05.12).
 */
final class FakeModelPort implements ModelPort {

    private final FakeAdminState state;

    FakeModelPort(FakeAdminState state) {
        this.state = state;
    }

    @Override
    public List<ModelRow> list() {
        synchronized (state) {
            return state.models.values().stream()
                    .sorted(Comparator.comparing((FakeModel m) -> m.createdAt).thenComparing(m -> m.version).reversed())
                    .map(FakeModel::row).toList();
        }
    }

    @Override
    public ModelDetail detail(String version) {
        synchronized (state) {
            var model = state.model(version);
            return new ModelDetail(model.row(), Optional.ofNullable(model.report), promotable(model),
                    model.rollbackTarget() && state.activePromotion().isEmpty());
        }
    }

    private boolean promotable(FakeModel model) {
        return model.status == ModelStatus.CHALLENGER && model.report != null && model.report.promotable()
                && state.activePromotion().isEmpty();
    }

    @Override
    public long promote(String version, String expectedChampion, String confirmVersion, UUID idempotencyKey) {
        synchronized (state) {
            var request = List.of("promote", version, String.valueOf(expectedChampion), String.valueOf(confirmVersion));
            var replayed = state.replay(idempotencyKey, request);
            if (replayed.isPresent()) {
                return replayed.get();
            }
            var model = state.model(version);
            if (!version.equals(confirmVersion)) {
                throw ValidationException.of("confirmVersion", "MISMATCH");
            }
            String champion = state.champion().map(m -> m.version).orElse(null);
            if (!Objects.equals(champion, expectedChampion)) {
                throw new ConflictException(ConflictException.CHAMPION_CHANGED,
                        "Championem jest teraz " + champion);
            }
            if (!promotable(model)) {
                throw new ConflictException(ConflictException.INVALID_STATE, "Model " + version + " nie jest promowalny");
            }
            long id = startProcedure(PromotionKind.PROMOTE, champion, model);
            state.updateRunOf(model, RunStatus.PROMOTING);
            state.remember(idempotencyKey, request, id);
            state.audit("MODEL_PROMOTION_STARTED", "model:" + version, "z " + champion);
            return id;
        }
    }

    @Override
    public long rollback(String targetVersion, UUID idempotencyKey) {
        synchronized (state) {
            var request = List.of("rollback", targetVersion);
            var replayed = state.replay(idempotencyKey, request);
            if (replayed.isPresent()) {
                return replayed.get();
            }
            var model = state.model(targetVersion);
            if (!model.rollbackTarget() || state.activePromotion().isPresent()) {
                throw new ConflictException(ConflictException.INVALID_STATE,
                        "Model " + targetVersion + " nie jest celem przywrócenia");
            }
            String champion = state.champion().map(m -> m.version).orElse(null);
            long id = startProcedure(PromotionKind.ROLLBACK, champion, model);
            state.remember(idempotencyKey, request, id);
            state.audit("MODEL_ROLLBACK_STARTED", "model:" + targetVersion, "z " + champion);
            return id;
        }
    }

    private long startProcedure(PromotionKind kind, String from, FakeModel to) {
        var promotion = new FakePromotion(state.nextPromotionId++, kind, from, to.version, state.now());
        state.promotions.put(promotion.id, promotion);
        state.bump();
        return promotion.id;
    }

    @Override
    public void reject(String version, String reason, UUID idempotencyKey) {
        if (reason == null || reason.isBlank()) {
            throw ValidationException.of("reason", "REQUIRED");
        }
        synchronized (state) {
            var request = List.of("reject", version, reason.strip());
            if (state.replay(idempotencyKey, request).isPresent()) {
                return;
            }
            var model = state.model(version);
            if (model.status != ModelStatus.CHALLENGER) {
                throw new ConflictException(ConflictException.INVALID_STATE, "Model " + version + " nie jest challengerem");
            }
            if (state.activePromotion().filter(p -> p.toVersion.equals(version)).isPresent()) {
                throw new ConflictException(ConflictException.INVALID_STATE,
                        "Trwa procedura wydania modelu " + version);
            }
            model.status = ModelStatus.REJECTED;
            state.bump();
            state.updateRunOf(model, RunStatus.REJECTED);
            state.remember(idempotencyKey, request, 0);
            state.audit("MODEL_REJECTED", "model:" + version, null);
        }
    }

    @Override
    public PromotionStatusView promotion(long id) {
        synchronized (state) {
            var promotion = state.promotion(id);
            if (!promotion.status.terminal() && state.shouldAdvance(++promotion.polls)
                    && ++promotion.ticks >= FakePromotion.RUNNING_TICKS) {
                finish(promotion);
            }
            return promotion.view();
        }
    }

    private void finish(FakePromotion promotion) {
        state.bump();
        promotion.finishedAt = state.now();
        var target = state.model(promotion.toVersion);
        if (target.smokeTestFailure != null) {
            promotion.status = PromotionStatus.FAILED;
            promotion.error = target.smokeTestFailure;
            if (promotion.kind == PromotionKind.PROMOTE) {
                state.updateRunOf(target, RunStatus.AWAITING_DECISION);
            }
            state.audit(promotion.kind == PromotionKind.ROLLBACK ? "MODEL_ROLLBACK_FAILED" : "MODEL_PROMOTION_FAILED",
                    "model:" + target.version, target.smokeTestFailure);
        } else {
            promotion.lambdaVersion = promotion.kind == PromotionKind.ROLLBACK ? target.lambdaVersion
                    : state.nextLambdaVersion();
            promotion.status = PromotionStatus.DONE;
            complete(promotion);
        }
    }

    private void complete(FakePromotion promotion) {
        var now = state.now();
        state.champion().ifPresent(old -> {
            old.status = ModelStatus.ARCHIVED;
            old.championTo = now;
        });
        var target = state.model(promotion.toVersion);
        target.status = ModelStatus.CHAMPION;
        target.championFrom = now;
        target.championTo = null;
        target.lambdaVersion = promotion.lambdaVersion;
        state.updateRunOf(target, RunStatus.PROMOTED);
        state.audit(promotion.kind == PromotionKind.ROLLBACK ? "MODEL_ROLLED_BACK" : "MODEL_PROMOTED", "model:" + target.version,
                "wersja Lambdy " + promotion.lambdaVersion);
    }
}
