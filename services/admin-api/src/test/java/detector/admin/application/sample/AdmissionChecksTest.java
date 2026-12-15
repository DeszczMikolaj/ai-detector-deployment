package detector.admin.application.sample;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.application.sample.AdmissionChecks.TokenRange;
import detector.admin.application.sample.LanguageDetector.Detection;
import detector.admin.application.text.NormalizedText;
import detector.admin.application.view.CheckCode;
import detector.admin.application.view.CheckSource;
import detector.admin.application.view.CheckStatus;
import java.util.Arrays;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AdmissionChecksTest {

    private static final NormalizedText TEXT = NormalizedText.of("Ala ma kota, a kot ma Alę.");

    private static AdmissionChecks with(Optional<Detection> detection) {
        return new AdmissionChecks(text -> detection, new TokenEstimator());
    }

    private static final AdmissionChecks POLISH = with(Optional.of(new Detection("pl", 0.95)));

    @Test
    void everyCheckCodeHasExactlyOneRow() {
        var admission = POLISH.check(TEXT, "CC BY 4.0", TokenRange.DEFAULT);
        assertThat(admission.checks()).extracting(c -> c.code()).containsExactlyInAnyOrder(CheckCode.values());
        assertThat(admission.tokenEstimate()).isEqualTo(new TokenEstimator().estimate(TEXT.text()));
    }

    @Test
    void duplicatesPassBecauseTheServiceRejectsThemBeforeSaving() {
        var admission = POLISH.check(TEXT, "CC BY 4.0", TokenRange.DEFAULT);
        assertThat(admission.check(CheckCode.EXACT_DUPLICATE).status()).isEqualTo(CheckStatus.PASSED);
        assertThat(admission.check(CheckCode.TEST_SET_DUPLICATE).status()).isEqualTo(CheckStatus.PASSED);
    }

    @Test
    void manualReviewWaitsForTheAdministrator() {
        var review = POLISH.check(TEXT, null, TokenRange.DEFAULT).check(CheckCode.MANUAL_REVIEW);
        assertThat(review.status()).isEqualTo(CheckStatus.PENDING);
        assertThat(review.source()).isEqualTo(CheckSource.MANUAL);
    }

    @Test
    void missingLicenseIsAWarning() {
        assertThat(POLISH.check(TEXT, null, TokenRange.DEFAULT).check(CheckCode.LICENSE_DECLARED).status())
                .isEqualTo(CheckStatus.WARNING);
        assertThat(POLISH.check(TEXT, "CC BY 4.0", TokenRange.DEFAULT).check(CheckCode.LICENSE_DECLARED).status())
                .isEqualTo(CheckStatus.PASSED);
    }

    @ParameterizedTest(name = "{0} tokenów → {1}")
    @CsvSource({
        "0, FAILED", "254, FAILED", "255, WARNING", "300, WARNING", "345, WARNING", "346, PASSED",
        "679, PASSED", "680, WARNING", "800, WARNING", "920, WARNING", "921, FAILED", "5000, FAILED"
    })
    void tokenRangeUsesFifteenPercentWarningBand(int estimate, CheckStatus expected) {
        var check = AdmissionChecks.tokenRange(estimate, TokenRange.DEFAULT);
        assertThat(check.status()).isEqualTo(expected);
        assertThat(check.detail()).contains("szacunek " + estimate);
    }

    @Test
    void tokenRangeFollowsSettings() {
        var narrow = new TokenRange(100, 200);
        assertThat(AdmissionChecks.tokenRange(150, narrow).status()).isEqualTo(CheckStatus.PASSED);
        assertThat(AdmissionChecks.tokenRange(300, narrow).status()).isEqualTo(CheckStatus.FAILED);
        assertThatThrownBy(() -> new TokenRange(800, 300)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TokenRange(0, 300)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "{0} ({1}) → {2}")
    @CsvSource({"pl, 0.95, PASSED", "pl, 0.80, PASSED", "pl, 0.79, WARNING", "en, 0.99, FAILED", "cs, 0.60, FAILED"})
    void languageCheck(String language, double confidence, CheckStatus expected) {
        var check = with(Optional.of(new Detection(language, confidence))).check(TEXT, null, TokenRange.DEFAULT)
                .check(CheckCode.LANGUAGE_PL);
        assertThat(check.status()).isEqualTo(expected);
        assertThat(check.detail()).startsWith("wykryto: " + language);
    }

    @Test
    void undetectedLanguageIsAWarning() {
        var check = with(Optional.empty()).check(TEXT, null, TokenRange.DEFAULT).check(CheckCode.LANGUAGE_PL);
        assertThat(check.status()).isEqualTo(CheckStatus.WARNING);
        assertThat(check.detail()).isEqualTo("nie ustalono języka");
    }

    @Test
    void encodingFailsOnReplacementAndControlCharacters() {
        assertThat(AdmissionChecks.encoding("Zwykły tekst\n\tz wcięciem.").status()).isEqualTo(CheckStatus.PASSED);
        var broken = AdmissionChecks.encoding("Zepsute �� kodowanie \u0007.");
        assertThat(broken.status()).isEqualTo(CheckStatus.FAILED);
        assertThat(broken.detail()).isEqualTo("znaki zastępcze U+FFFD: 2, znaki sterujące: 1");
    }

    @Test
    void detectionRejectsConfidenceOutsideZeroOne() {
        for (double bad : Arrays.asList(-0.1, 1.1, Double.NaN)) {
            assertThatThrownBy(() -> new Detection("pl", bad)).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
