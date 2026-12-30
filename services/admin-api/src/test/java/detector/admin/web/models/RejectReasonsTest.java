package detector.admin.web.models;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.application.port.ValidationException;
import detector.admin.web.ui.Texts;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

/** Powód odrzucenia: lista + opis składane do tekstu ≤ 500 znaków (decyzja 16.12), z katalogu komunikatów panelu. */
class RejectReasonsTest {

    private static final Texts TEXTS = texts();

    private static Texts texts() {
        var source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return new Texts(source);
    }

    @Test
    void labelAloneOrLabelWithDescription() {
        assertThat(RejectReasons.compose("CALIBRATION", "  ", TEXTS)).isEqualTo("Słabsza kalibracja niż u championa");
        assertThat(RejectReasons.compose("WORSE_SLICE", " domena blog −0,03 ", TEXTS))
                .isEqualTo("Gorszy w przekroju domeny lub generatora: domena blog −0,03");
    }

    @Test
    void reasonIsRequiredAndMustComeFromTheList() {
        assertThatThrownBy(() -> RejectReasons.compose(null, "opis", TEXTS)).isInstanceOf(ValidationException.class)
                .hasMessage("reasonCode:REQUIRED");
        assertThatThrownBy(() -> RejectReasons.compose("HACK", "opis", TEXTS)).hasMessage("reasonCode:UNKNOWN");
    }

    @Test
    void otherNeedsADescription() {
        assertThatThrownBy(() -> RejectReasons.compose("OTHER", " ", TEXTS)).hasMessage("description:REQUIRED");
        assertThat(RejectReasons.compose("OTHER", "test na nowym zbiorze", TEXTS))
                .isEqualTo("Inny powód: test na nowym zbiorze");
    }

    @Test
    void descriptionLimitKeepsTheWholeTextWithinTheColumnLimit() {
        String longest = "x".repeat(RejectReasons.DESCRIPTION_MAX_LENGTH);
        for (String code : RejectReasons.codes()) {
            assertThat(RejectReasons.compose(code, longest, TEXTS)).hasSizeLessThanOrEqualTo(RejectReasons.MAX_LENGTH);
        }
        assertThatThrownBy(() -> RejectReasons.compose("OTHER", longest + "x", TEXTS))
                .hasMessage("description:TOO_LONG");
    }
}
