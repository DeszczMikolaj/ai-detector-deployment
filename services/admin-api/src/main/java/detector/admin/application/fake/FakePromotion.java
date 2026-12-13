package detector.admin.application.fake;

import detector.admin.application.view.PromotionStatusView;
import detector.admin.application.view.PromotionStep;
import java.util.Optional;

/** Procedura wydania w atrapie: promocja zaczyna od {@code CREATING_VERSION}, przywrócenie od {@code SMOKE_TEST}. */
final class FakePromotion {

    final long id;
    final String fromVersion;
    final String toVersion;
    final boolean rollback;
    PromotionStep step;
    Integer lambdaVersion;
    int polls;

    FakePromotion(long id, String fromVersion, String toVersion, boolean rollback, Integer lambdaVersion) {
        this.id = id;
        this.fromVersion = fromVersion;
        this.toVersion = toVersion;
        this.rollback = rollback;
        this.lambdaVersion = lambdaVersion;
        this.step = rollback ? PromotionStep.SMOKE_TEST : PromotionStep.CREATING_VERSION;
    }

    PromotionStatusView view() {
        return new PromotionStatusView(id, fromVersion, toVersion, step, step.terminal(), lambdaVersion,
                Optional.empty());
    }
}
