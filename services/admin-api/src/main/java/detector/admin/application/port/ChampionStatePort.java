package detector.admin.application.port;

import java.util.Optional;

/** Champion zapisany w bazie (rejestr modeli). Do porównania z aliasem przy starcie (zasada P7). */
public interface ChampionStatePort {

    /** @return champion z rejestru albo pusty, jeśli rejestr nie ma jeszcze championa */
    Optional<RecordedChampion> recordedChampion();

    /**
     * @param version  wersja Lambdy zapisana przy ostatniej promocji lub rollbacku
     * @param modelUri prefiks modelu zapisany w rejestrze
     */
    record RecordedChampion(String version, String modelUri) {
    }
}
