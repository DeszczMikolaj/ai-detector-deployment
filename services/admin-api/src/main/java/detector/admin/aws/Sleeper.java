package detector.admin.aws;

import java.time.Duration;

/** Odczekanie między próbami (odpytywanie stanu Lambdy, rozgrzewanie) — w testach zastępowane atrapą. */
@FunctionalInterface
interface Sleeper {

    void sleep(Duration duration);

    Sleeper REAL = duration -> {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Przerwano oczekiwanie", e);
        }
    };
}
