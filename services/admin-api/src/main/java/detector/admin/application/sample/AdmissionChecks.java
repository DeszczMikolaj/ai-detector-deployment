package detector.admin.application.sample;

import detector.admin.application.text.NormalizedText;
import detector.admin.application.view.CheckCode;
import detector.admin.application.view.CheckResult;
import detector.admin.application.view.CheckSource;
import detector.admin.application.view.CheckStatus;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Wstępna walidacja próbki przy przyjęciu (U-05, U-33, rys. 22): wynik w czasie żądania, czyli w ≤ 60 s (WF-A-06).
 * Wiążąco liczbę tokenów i zakres sprawdza etap VALIDATE; tutaj {@code token_count_exact = false}.
 *
 * <p>Kontrole duplikatów wykonuje serwis przed zapisem: duplikat w ogóle nie trafia do bazy (422 z linkiem do
 * istniejącej próbki), więc dla zapisywanej próbki {@code EXACT_DUPLICATE} i {@code TEST_SET_DUPLICATE} są zaliczone.
 */
public final class AdmissionChecks {

    /** Szacunek w odległości ≤ 15 % od granicy zakresu daje {@code warning} (U-05). */
    public static final double TOKEN_WARNING_MARGIN = 0.15;

    /** Polski z mniejszą pewnością daje {@code warning}, a nie {@code passed}. */
    public static final double POLISH_MIN_CONFIDENCE = 0.80;

    private final LanguageDetector languageDetector;
    private final TokenEstimator tokenEstimator;

    public AdmissionChecks(LanguageDetector languageDetector, TokenEstimator tokenEstimator) {
        this.languageDetector = Objects.requireNonNull(languageDetector, "languageDetector");
        this.tokenEstimator = Objects.requireNonNull(tokenEstimator, "tokenEstimator");
    }

    /** Zakres liczby tokenów z ustawień {@code validate.token_min} i {@code validate.token_max} (U-33). */
    public record TokenRange(int min, int max) {

        public static final TokenRange DEFAULT = new TokenRange(300, 800);

        public TokenRange {
            if (min < 1 || max <= min) {
                throw new IllegalArgumentException("niepoprawny zakres tokenów: " + min + "–" + max);
            }
        }
    }

    /**
     * @param tokenEstimate szacunek do {@code core.sample.token_count}
     * @param checks        wiersze {@code core.sample_check}, po jednym dla każdego {@link CheckCode}
     */
    public record Admission(int tokenEstimate, List<CheckResult> checks) {

        public Admission {
            checks = List.copyOf(checks);
        }

        public CheckResult check(CheckCode code) {
            return checks.stream().filter(c -> c.code() == code).findFirst().orElseThrow();
        }
    }

    public Admission check(NormalizedText text, String license, TokenRange range) {
        int estimate = tokenEstimator.estimate(text.text());
        return new Admission(estimate, List.of(
                tokenRange(estimate, range),
                language(text.text()),
                encoding(text.text()),
                auto(CheckCode.EXACT_DUPLICATE, CheckStatus.PASSED, null),
                auto(CheckCode.TEST_SET_DUPLICATE, CheckStatus.PASSED, null),
                license == null || license.isEmpty()
                        ? auto(CheckCode.LICENSE_DECLARED, CheckStatus.WARNING, "brak licencji")
                        : auto(CheckCode.LICENSE_DECLARED, CheckStatus.PASSED, null),
                new CheckResult(CheckCode.MANUAL_REVIEW, CheckStatus.PENDING, CheckSource.MANUAL, null)));
    }

    static CheckResult tokenRange(int estimate, TokenRange range) {
        String detail = "szacunek " + estimate + " tokenów (zakres " + range.min() + "–" + range.max() + ")";
        boolean nearMin = Math.abs(estimate - range.min()) <= TOKEN_WARNING_MARGIN * range.min();
        boolean nearMax = Math.abs(estimate - range.max()) <= TOKEN_WARNING_MARGIN * range.max();
        CheckStatus status;
        if (nearMin || nearMax) {
            status = CheckStatus.WARNING;
        } else if (estimate < range.min() || estimate > range.max()) {
            status = CheckStatus.FAILED;
        } else {
            status = CheckStatus.PASSED;
        }
        return auto(CheckCode.TOKEN_RANGE, status, detail);
    }

    CheckResult language(String text) {
        return languageDetector.detect(text)
                .map(d -> {
                    String detail = "wykryto: " + d.language() + " (" + String.format(Locale.ROOT, "%.2f", d.confidence()) + ")";
                    if (!"pl".equals(d.language())) {
                        return auto(CheckCode.LANGUAGE_PL, CheckStatus.FAILED, detail);
                    }
                    return auto(CheckCode.LANGUAGE_PL,
                            d.confidence() >= POLISH_MIN_CONFIDENCE ? CheckStatus.PASSED : CheckStatus.WARNING, detail);
                })
                .orElseGet(() -> auto(CheckCode.LANGUAGE_PL, CheckStatus.WARNING, "nie ustalono języka"));
    }

    /**
     * Kodowanie: znak zastępczy U+FFFD (ślad błędnego dekodowania) albo znaki sterujące inne niż tabulacja i LF.
     * Osierocony surogat odrzuca już normalizacja.
     */
    static CheckResult encoding(String text) {
        long replacement = text.codePoints().filter(cp -> cp == 0xFFFD).count();
        long control = text.codePoints()
                .filter(cp -> Character.getType(cp) == Character.CONTROL && cp != '\t' && cp != '\n')
                .count();
        if (replacement == 0 && control == 0) {
            return auto(CheckCode.ENCODING, CheckStatus.PASSED, null);
        }
        return auto(CheckCode.ENCODING, CheckStatus.FAILED,
                "znaki zastępcze U+FFFD: " + replacement + ", znaki sterujące: " + control);
    }

    private static CheckResult auto(CheckCode code, CheckStatus status, String detail) {
        return new CheckResult(code, status, CheckSource.AUTO, detail);
    }
}
