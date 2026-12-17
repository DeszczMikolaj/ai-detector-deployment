package detector.admin.application.champion;

import detector.admin.application.port.ChampionStatePort;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Atrapa rejestru championa w pamięci dla testów uzgadniania aliasu. W aplikacji port implementuje
 * {@code detector.admin.persistence.ChampionStateAdapter} na rejestrze modeli w PostgreSQL (R02).
 */
public class InMemoryChampionState implements ChampionStatePort {

    private final AtomicReference<RecordedChampion> champion = new AtomicReference<>();

    @Override
    public Optional<RecordedChampion> recordedChampion() {
        return Optional.ofNullable(champion.get());
    }

    public void record(RecordedChampion recorded) {
        champion.set(recorded);
    }
}
