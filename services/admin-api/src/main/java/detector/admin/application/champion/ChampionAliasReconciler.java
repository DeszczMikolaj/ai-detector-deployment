package detector.admin.application.champion;

import detector.admin.application.port.ChampionAliasPort;
import detector.admin.application.port.ChampionPair;
import detector.admin.application.port.ChampionStatePort;
import detector.admin.application.port.ChampionStatePort.RecordedChampion;
import detector.admin.application.port.ExternalServiceException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Zasada P7: źródłem prawdy o championie jest alias {@code champion}. Po starcie admin-api porównuje go z rejestrem
 * w bazie; rozjazd zgłasza zdarzeniem {@code champion_alias_mismatch} w logu i statusem {@code championAlias}
 * w {@code /actuator/health}. Aliasu nigdy nie zmienia — decyzję podejmuje administrator.
 */
@Component
public class ChampionAliasReconciler {

    private static final Logger log = LoggerFactory.getLogger(ChampionAliasReconciler.class);

    private final ChampionAliasPort aliasPort;
    private final ChampionStatePort statePort;
    private final Clock clock;
    private final AtomicReference<ChampionSync> last = new AtomicReference<>(ChampionSync.notChecked());

    @Autowired
    public ChampionAliasReconciler(ChampionAliasPort aliasPort, ChampionStatePort statePort) {
        this(aliasPort, statePort, Clock.systemUTC());
    }

    ChampionAliasReconciler(ChampionAliasPort aliasPort, ChampionStatePort statePort, Clock clock) {
        this.aliasPort = aliasPort;
        this.statePort = statePort;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        reconcile();
    }

    public ChampionSync reconcile() {
        ChampionSync result;
        try {
            ChampionPair alias = aliasPort.readChampion();
            Optional<RecordedChampion> recorded = statePort.recordedChampion();
            if (recorded.isEmpty()) {
                result = new ChampionSync(ChampionSync.Status.UNKNOWN, "Rejestr modeli nie ma championa", alias,
                        null, clock.instant());
                log.atInfo().addKeyValue("event", "champion_alias_unregistered")
                        .addKeyValue("alias_version", alias.version())
                        .log("Alias champion → wersja {}, rejestr modeli pusty", alias.version());
            } else {
                result = compare(alias, recorded.get());
            }
        } catch (ExternalServiceException e) {
            result = new ChampionSync(ChampionSync.Status.UNKNOWN, e.getMessage(), null, null, clock.instant());
            log.atWarn().addKeyValue("event", "champion_alias_unchecked")
                    .log("Nie sprawdzono zgodności aliasu champion: {}", e.getMessage());
        }
        last.set(result);
        return result;
    }

    public ChampionSync lastResult() {
        return last.get();
    }

    private ChampionSync compare(ChampionPair alias, RecordedChampion recorded) {
        List<String> differences = new ArrayList<>();
        if (!Objects.equals(alias.version(), recorded.version())) {
            differences.add("wersja: alias " + alias.version() + ", rejestr " + recorded.version());
        }
        if (!Objects.equals(alias.modelUri(), recorded.modelUri())) {
            differences.add("model: alias " + alias.modelUri() + ", rejestr " + recorded.modelUri());
        }
        if (differences.isEmpty()) {
            return new ChampionSync(ChampionSync.Status.IN_SYNC, "Alias zgodny z rejestrem", alias, recorded,
                    clock.instant());
        }
        String detail = String.join("; ", differences);
        log.atError().addKeyValue("event", "champion_alias_mismatch")
                .addKeyValue("alias_version", alias.version()).addKeyValue("alias_model_uri", alias.modelUri())
                .addKeyValue("registry_version", recorded.version())
                .addKeyValue("registry_model_uri", recorded.modelUri())
                .log("Alias champion niezgodny z rejestrem modeli: {}", detail);
        return new ChampionSync(ChampionSync.Status.OUT_OF_SYNC, detail, alias, recorded, clock.instant());
    }
}
