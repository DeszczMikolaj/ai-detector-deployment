package detector.admin.application.champion;

import detector.admin.application.port.ChampionStatePort;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/**
 * Tymczasowy rejestr championa w pamięci — do czasu R02 (rejestr modeli w PostgreSQL). Po dodaniu adaptera
 * {@link ChampionStatePort} na repozytorium JPA tę klasę usuwamy. Pusty po starcie, więc uzgadnianie daje
 * {@code UNKNOWN} („rejestr nie ma championa”).
 */
@Component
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
