package detector.admin.web.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

/** Polskie formaty: przecinek dziesiętny, spacja tysięcy, czas warszawski, kreska dla braku wartości. */
class FormatsTest {

    /** Raport z bazy podaje NaN, gdy brakuje metryki (np. ECE championa, P09). */
    @Test
    void missingMetricIsADashNotNaN() {
        assertThat(Formats.decimal(Double.NaN, 3)).isEqualTo("\u2014");
        assertThat(Formats.signed(Double.NaN, 3)).isEqualTo("\u2014");
    }

    @Test
    void numbersUsePolishSeparatorsAndDashForMissing() {
        assertThat(Formats.decimal(0.9138, 3)).isEqualTo("0,914");
        assertThat(Formats.decimal(null, 2)).isEqualTo("—");
        assertThat(Formats.integer(1234)).as("niełamliwa spacja tysięcy").matches("1\\h234");
        assertThat(Formats.integer(null)).isEqualTo("—");
    }

    @Test
    void deltasCarryAnExplicitSignWithTypographicMinus() {
        assertThat(Formats.signed(0.0123, 3)).isEqualTo("+0,012");
        assertThat(Formats.signed(-0.0071, 3)).isEqualTo("\u22120,007");
        assertThat(Formats.signed(0.0, 3)).isEqualTo("0,000");
        assertThat(Formats.signed(-0.0001, 3)).as("zaokrąglone do zera bez znaku").isEqualTo("0,000");
        assertThat(Formats.signed(null, 3)).isEqualTo("—");
    }

    @Test
    void sharesBytesAndHashes() {
        assertThat(Formats.percent(0.7, 0)).matches("70\\h%");
        assertThat(Formats.percent(0.125, 1)).matches("12,5\\h%");
        assertThat(Formats.bytes(6_720_000_000L)).matches("6,72\\hGB");
        assertThat(Formats.bytes(512_000_000L)).matches("512\\hMB");
        assertThat(Formats.bytes(900L)).matches("900\\hB");
        assertThat(Formats.hashPrefix("0123456789abcdef0123")).isEqualTo("0123456789ab…");
        assertThat(Formats.hashPrefix("abc")).isEqualTo("abc");
        assertThat(Formats.hashPrefix(null)).isEqualTo("—");
    }

    @Test
    void durationsAreShortAndNeverNegative() {
        assertThat(Formats.duration(java.time.Duration.ofSeconds(42))).isEqualTo("42 s");
        assertThat(Formats.duration(java.time.Duration.ofSeconds(185))).isEqualTo("3 min 05 s");
        assertThat(Formats.duration(java.time.Duration.ofMinutes(62))).isEqualTo("1 h 02 min");
        assertThat(Formats.duration(java.time.Duration.ofSeconds(-5))).isEqualTo("0 s");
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
