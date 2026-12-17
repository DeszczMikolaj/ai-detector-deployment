package detector.admin.application.fake;

import detector.admin.application.view.PromotionKind;
import detector.admin.application.view.PromotionStatus;
import detector.admin.application.view.PromotionStatusView;
import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * Procedura wydania w atrapie: przez {@link #RUNNING_TICKS} ticków {@code RUNNING}, potem {@code DONE} albo
 * {@code FAILED}. Wersja Lambdy pojawia się dopiero na końcu, bo release-client zwraca ją po całej procedurze.
 */
final class FakePromotion {

    /** Ile ticków procedura zostaje w {@code RUNNING}; przy domyślnym ticku co 2 odczyty to ok. 12 s pollingu. */
    static final int RUNNING_TICKS = 3;

    final long id;
    final PromotionKind kind;
    final String fromVersion;
    final String toVersion;
    final OffsetDateTime startedAt;
    PromotionStatus status = PromotionStatus.RUNNING;
    Integer lambdaVersion;
    String error;
    OffsetDateTime finishedAt;
    int polls;
    int ticks;

    FakePromotion(long id, PromotionKind kind, String fromVersion, String toVersion, OffsetDateTime startedAt) {
        this.id = id;
        this.kind = kind;
        this.fromVersion = fromVersion;
        this.toVersion = toVersion;
        this.startedAt = startedAt;
    }

    PromotionStatusView view() {
        return new PromotionStatusView(id, kind, fromVersion, toVersion, status, status.terminal(), lambdaVersion,
                Optional.ofNullable(error), startedAt, Optional.ofNullable(finishedAt));
    }
}
