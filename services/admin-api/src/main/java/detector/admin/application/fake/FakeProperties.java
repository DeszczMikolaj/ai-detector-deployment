package detector.admin.application.fake;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Ustawienia atrap ({@code detector.fake.*}, tylko profil {@code fake}).
 *
 * @param runTickEvery co które wywołanie {@code status()} (i {@code promotion()}) przesuwa uruchomienie lub procedurę
 *                     wydania o krok, 1–10; domyślnie 2 — w demo widać zarówno 204 (bez zmian), jak i postęp
 * @param failingChunk czy jedna porcja generacji pada i uruchomienie czeka na ponowienie z listy zadań (domyślnie tak,
 *                     WF-P-08); przy wyłączonej fladze {@code admin.runs.chunk-retry-enabled} ustaw {@code false},
 *                     inaczej uruchomienie zostanie na generacji
 */
@ConfigurationProperties("detector.fake")
public record FakeProperties(@DefaultValue("2") int runTickEvery, @DefaultValue("true") boolean failingChunk) {

    public static final int MIN_TICK = 1;
    public static final int MAX_TICK = 10;

    @ConstructorBinding
    public FakeProperties {
        if (runTickEvery < MIN_TICK || runTickEvery > MAX_TICK) {
            throw new IllegalArgumentException(
                    "detector.fake.run-tick-every musi być w zakresie " + MIN_TICK + "–" + MAX_TICK);
        }
    }

    FakeProperties(int runTickEvery) {
        this(runTickEvery, true);
    }
}
