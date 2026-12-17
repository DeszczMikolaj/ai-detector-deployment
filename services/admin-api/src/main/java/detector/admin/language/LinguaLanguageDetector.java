package detector.admin.language;

import com.github.pemistahl.lingua.api.Language;
import com.github.pemistahl.lingua.api.LanguageDetectorBuilder;
import detector.admin.application.sample.LanguageDetector;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;

/**
 * Wykrywanie języka biblioteką Lingua (U-05, kontrola {@code LANGUAGE_PL}).
 *
 * <p>Tylko języki, z którymi polski tekst realnie można pomylić albo które trafiają do korpusów (pokrewne słowiańskie,
 * angielski, niemiecki), w trybie niskiej dokładności: modele trigramów zamiast wszystkich n-gramów, co wystarcza dla
 * tekstów od ok. 120 znaków, a próbki mają setki tokenów. Modele ładują się przy pierwszym użyciu.
 */
public final class LinguaLanguageDetector implements LanguageDetector {

    static final List<Language> LANGUAGES = List.of(Language.POLISH, Language.ENGLISH, Language.GERMAN, Language.CZECH,
            Language.SLOVAK, Language.RUSSIAN, Language.UKRAINIAN);

    private final com.github.pemistahl.lingua.api.LanguageDetector lingua;

    public LinguaLanguageDetector() {
        this.lingua = LanguageDetectorBuilder.fromLanguages(LANGUAGES.toArray(Language[]::new))
                .withLowAccuracyMode()
                .build();
    }

    @Override
    public Optional<Detection> detect(String text) {
        SortedMap<Language, Double> values = lingua.computeLanguageConfidenceValues(text);
        if (values.isEmpty()) {
            return Optional.empty();
        }
        Map.Entry<Language, Double> best = values.entrySet().iterator().next();  // posortowane malejąco
        if (best.getKey() == Language.UNKNOWN) {
            return Optional.empty();
        }
        double confidence = Math.clamp(best.getValue(), 0.0, 1.0);
        return Optional.of(new Detection(best.getKey().getIsoCode639_1().name().toLowerCase(Locale.ROOT), confidence));
    }
}
