package detector.admin.application.port;

import java.util.Objects;

/**
 * Operacja sprzeczna z bieżącym stanem — web-errors odpowiada 409, a panel proponuje odświeżenie widoku.
 *
 * @see #RUN_ACTIVE
 */
public class ConflictException extends RuntimeException {

    /** Trwa inne uruchomienie douczania. */
    public static final String RUN_ACTIVE = "RUN_ACTIVE";
    /** Champion zmienił się od wyświetlenia formularza ({@code expectedChampion}). */
    public static final String CHAMPION_CHANGED = "CHAMPION_CHANGED";
    /** Ten sam klucz idempotencji użyty z innymi danymi. */
    public static final String IDEMPOTENCY_KEY_REUSED = "IDEMPOTENCY_KEY_REUSED";
    /** Operacja niedozwolona w bieżącym stanie obiektu (np. zatwierdzenie odrzuconej próbki). */
    public static final String INVALID_STATE = "INVALID_STATE";

    private final String code;

    public ConflictException(String code, String message) {
        super(message);
        this.code = Objects.requireNonNull(code, "code");
    }

    /** Kod komunikatu w katalogu (jedna ze stałych tej klasy). */
    public String code() {
        return code;
    }
}
