package detector.admin.application.sample;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Szacunek liczby tokenów przy przyjęciu próbki (U-05): dokładną liczbę liczy spaCy dopiero w etapie VALIDATE, bo
 * tokenizator działa tylko w Pythonie (OGR-05). Tokenem jest to, co {@code detector_features} liczy jako token, czyli
 * token spaCy bez znaków białych; interpunkcja liczy się osobno.
 *
 * <p>Przybliżenie tokenizatora spaCy dla polskiego: słowo (litery, znaki łączące, cyfry), liczba z separatorem
 * dziesiętnym albo czasu ({@code 3,5}, {@code 12:30}), wielokropek, a poza tym każdy pojedynczy znak niebiały.
 * Błąd szacunku względem spaCy mierzy {@code scripts/measure_token_estimate.py}; wynik jest w README admin-api.
 */
public final class TokenEstimator {

    private static final Pattern TOKEN = Pattern.compile(
            "\\p{N}+(?:[.,:]\\p{N}+)+"  // liczba z separatorem: spaCy nie dzieli „3,5” ani „12:30”
                    + "|[\\p{L}\\p{M}\\p{N}_]+"  // słowo; łącznik dzieli wyrazy złożone, jak infiks spaCy
                    + "|\\.{2,}|…"  // wielokropek to jeden token
                    + "|\\S",  // każdy inny znak niebiały, np. interpunkcja, emoji
            Pattern.UNICODE_CHARACTER_CLASS);

    /** Szacowana liczba tokenów tekstu znormalizowanego. */
    public int estimate(String text) {
        Matcher m = TOKEN.matcher(text);
        int count = 0;
        while (m.find()) {
            count++;
        }
        return count;
    }
}
