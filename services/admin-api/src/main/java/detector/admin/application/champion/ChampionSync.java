package detector.admin.application.champion;

import detector.admin.application.port.ChampionPair;
import detector.admin.application.port.ChampionStatePort.RecordedChampion;
import java.time.Instant;

/**
 * Wynik uzgodnienia aliasu {@code champion} z rejestrem w bazie (zasada P7).
 *
 * @param status    {@code IN_SYNC}, {@code OUT_OF_SYNC} albo {@code UNKNOWN} (AWS niedostępny/wyłączony, pusty rejestr)
 * @param detail    opis dla człowieka
 * @param alias     para z aliasu albo {@code null}, jeśli nie udało się jej odczytać
 * @param recorded  champion z rejestru albo {@code null}
 * @param checkedAt kiedy sprawdzono; {@code null} — jeszcze nie sprawdzano
 */
public record ChampionSync(Status status, String detail, ChampionPair alias, RecordedChampion recorded,
                           Instant checkedAt) {

    public enum Status {
        IN_SYNC,
        OUT_OF_SYNC,
        UNKNOWN
    }

    static ChampionSync notChecked() {
        return new ChampionSync(Status.UNKNOWN, "Uzgodnienie jeszcze nie wykonane", null, null, null);
    }
}
