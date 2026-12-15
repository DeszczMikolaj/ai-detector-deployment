package detector.admin.application.sample;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Przykłady zgodne z tokenizatorem spaCy dla polskiego (token = token spaCy bez znaków białych). */
class TokenEstimatorTest {

    private final TokenEstimator estimator = new TokenEstimator();

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', textBlock = """
            Ala ma kota.                              | 4
            Zażółć gęślą jaźń!                        | 4
            Cena wzrosła o 3,5 % w 2024 r.            | 9
            Spotkanie o 12:30, potem obiad...         | 7
            biało-czerwony                            | 3
            Czy to „prawda”? Tak…                     | 8
            Emoji 😀 liczy się raz                    | 5
            ''                                        | 0
            """)
    void countsWordsNumbersAndPunctuation(String text, int expected) {
        assertThat(estimator.estimate(text)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            akapit pierwszy.\\n\\nakapit drugi.  | 6
            słowo\\twe\\u00a0wcięciu             | 3
            """)
    void whitespaceOfAnyKindSeparatesTokens(String escaped, int expected) {
        String text = escaped.replace("\\n", "\n").replace("\\t", "\t").replace("\\u00a0", " ");
        assertThat(estimator.estimate(text)).isEqualTo(expected);
    }
}
