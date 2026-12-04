package detector.admin.application.champion;

import detector.admin.application.port.ChampionPair;
import detector.admin.application.port.ChampionStatePort.RecordedChampion;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.health.contributor.Status;
import org.springframework.stereotype.Component;

/**
 * Komponent {@code championAlias} w {@code /actuator/health}: wynik ostatniego uzgodnienia (P7). {@code OUT_OF_SYNC}
 * ma kod HTTP 200 ({@code application.yaml}) — rozjazd wymaga decyzji człowieka, a nie restartu kontenera.
 */
@Component
class ChampionAliasHealthIndicator implements HealthIndicator {

    static final Status OUT_OF_SYNC = new Status("OUT_OF_SYNC", "Alias champion niezgodny z rejestrem modeli");

    private final ChampionAliasReconciler reconciler;

    ChampionAliasHealthIndicator(ChampionAliasReconciler reconciler) {
        this.reconciler = reconciler;
    }

    @Override
    public Health health() {
        ChampionSync sync = reconciler.lastResult();
        Health.Builder health = switch (sync.status()) {
            case IN_SYNC -> Health.up();
            case OUT_OF_SYNC -> Health.status(OUT_OF_SYNC);
            case UNKNOWN -> Health.unknown();
        };
        health.withDetail("detail", sync.detail());
        ChampionPair alias = sync.alias();
        if (alias != null) {
            health.withDetail("aliasVersion", alias.version());
            if (alias.modelUri() != null) {
                health.withDetail("aliasModelUri", alias.modelUri());
            }
        }
        RecordedChampion recorded = sync.recorded();
        if (recorded != null) {
            health.withDetail("registryVersion", recorded.version());
        }
        if (sync.checkedAt() != null) {
            health.withDetail("checkedAt", sync.checkedAt().toString());
        }
        return health.build();
    }
}
