package detector.admin.web.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

/** Polskie formaty: przecinek dziesiętny, spacja tysięcy, czas warszawski, kreska dla braku wartości. */
class FormatsTest {

    @Test
    void numbersUsePolishSeparatorsAndDashForMissing() {
        assertThat(Formats.decimal(0.9138, 3)).isEqualTo("0,914");
        assertThat(Formats.decimal(null, 2)).isEqualTo("—");
        assertThat(Formats.integer(1234)).as("niełamliwa spacja tysięcy").matches("1\\h234");
        assertThat(Formats.integer(null)).isEqualTo("—");
    }

    @Test
    void datesAreShownInWarsawTime() {
        var t = OffsetDateTime.parse("2026-12-14T08:00:00Z");
        assertThat(Formats.dateTime(t)).isEqualTo("14.12.2026 09:00");
        assertThat(Formats.dateTime(null)).isEqualTo("—");
        assertThat(Formats.isoDateTime(t)).isEqualTo("2026-12-14T08:00Z");
        assertThat(Formats.isoDateTime(null)).isNull();
    }
}
