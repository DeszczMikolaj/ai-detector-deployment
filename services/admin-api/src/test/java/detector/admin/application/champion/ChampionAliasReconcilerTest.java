package detector.admin.application.champion;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.port.ChampionAliasPort;
import detector.admin.application.port.ChampionPair;
import detector.admin.application.port.ChampionStatePort.RecordedChampion;
import detector.admin.application.port.ExternalServiceException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;

class ChampionAliasReconcilerTest {

    private static final Instant NOW = Instant.parse("2026-12-04T22:00:00Z");
    private static final ChampionPair ALIAS = new ChampionPair("8", "repo:7c515ae", "s3://b/models/v1/", null);

    private final InMemoryChampionState state = new InMemoryChampionState();
    private ChampionAliasPort aliasPort = () -> ALIAS;

    private ChampionAliasReconciler reconciler() {
        return new ChampionAliasReconciler(aliasPort, state, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void notCheckedBeforeFirstRun() {
        ChampionAliasReconciler reconciler = reconciler();

        assertThat(reconciler.lastResult().status()).isEqualTo(ChampionSync.Status.UNKNOWN);
        assertThat(health(reconciler).getStatus()).isEqualTo(Status.UNKNOWN);
    }

    @Test
    void inSyncWhenRegistryMatchesAlias() {
        state.record(new RecordedChampion("8", "s3://b/models/v1/"));
        ChampionAliasReconciler reconciler = reconciler();

        reconciler.onApplicationReady();

        assertThat(reconciler.lastResult().status()).isEqualTo(ChampionSync.Status.IN_SYNC);
        Health health = health(reconciler);
        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsEntry("aliasVersion", "8").containsEntry("registryVersion", "8")
                .containsEntry("checkedAt", NOW.toString());
    }

    @Test
    void outOfSyncWhenVersionOrModelDiffers() {
        state.record(new RecordedChampion("6", "s3://b/models/v0/"));
        ChampionAliasReconciler reconciler = reconciler();

        ChampionSync sync = reconciler.reconcile();

        assertThat(sync.status()).isEqualTo(ChampionSync.Status.OUT_OF_SYNC);
        assertThat(sync.detail()).contains("wersja: alias 8, rejestr 6").contains("model:");
        assertThat(health(reconciler).getStatus()).isEqualTo(ChampionAliasHealthIndicator.OUT_OF_SYNC);
    }

    @Test
    void unknownWhenRegistryIsEmpty() {
        ChampionSync sync = reconciler().reconcile();

        assertThat(sync.status()).isEqualTo(ChampionSync.Status.UNKNOWN);
        assertThat(sync.alias()).isEqualTo(ALIAS);
        assertThat(sync.detail()).contains("Rejestr");
    }

    @Test
    void unknownWhenAwsIsUnavailable() {
        aliasPort = () -> {
            throw new ExternalServiceException("AWS niedostępny");
        };
        ChampionAliasReconciler reconciler = reconciler();

        ChampionSync sync = reconciler.reconcile();

        assertThat(sync.status()).isEqualTo(ChampionSync.Status.UNKNOWN);
        assertThat(sync.detail()).isEqualTo("AWS niedostępny");
        assertThat(health(reconciler).getDetails()).containsEntry("detail", "AWS niedostępny");
    }

    private static Health health(ChampionAliasReconciler reconciler) {
        return new ChampionAliasHealthIndicator(reconciler).health();
    }
}
