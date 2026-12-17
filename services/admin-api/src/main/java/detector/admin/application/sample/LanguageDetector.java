package detector.admin.application.sample;

import java.util.Objects;
import java.util.Optional;

/**
 * Wykrywanie języka tekstu przy przyjęciu próbki (kontrola {@code LANGUAGE_PL}, U-05). Port: aplikacja nie zależy od
 * biblioteki, a testy używają atrapy.
 */
public interface LanguageDetector {

    /**
     * @param text tekst znormalizowany
     * @return najbardziej prawdopodobny język albo {@code Optional.empty()}, gdy języka nie da się ustalić
     *         (np. tekst bez liter)
     */
    Optional<Detection> detect(String text);

    /**
     * @param language   kod ISO 639-1 małymi literami, np. {@code pl}
     * @param confidence pewność 0–1 według biblioteki
     */
    record Detection(String language, double confidence) {

        public Detection {
            Objects.requireNonNull(language, "language");
            if (confidence < 0 || confidence > 1 || Double.isNaN(confidence)) {
                throw new IllegalArgumentException("pewność spoza 0–1: " + confidence);
            }
        }
    }
}
