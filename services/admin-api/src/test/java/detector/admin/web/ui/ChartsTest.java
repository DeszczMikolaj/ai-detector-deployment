package detector.admin.web.ui;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.view.CalibrationBin;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChartsTest {

    @Test
    void calibrationPointsGoUpForHigherObservedRateAndSkipEmptyBins() {
        var bins = List.of(new CalibrationBin(0, 0.1, 0.05, 0.04, 180),
                new CalibrationBin(0.1, 0.2, Double.NaN, Double.NaN, 0),
                new CalibrationBin(0.9, 1, 0.95, 1.2, 180));

        assertThat(Charts.calibrationPoints(bins)).isEqualTo("5.0,96.0 95.0,0.0");
        assertThat(Charts.calibrationPoints(List.of())).isEmpty();
    }

    @Test
    void shareOfARowCell() {
        assertThat(Charts.share(3, 1)).isEqualTo(0.75);
        assertThat(Charts.share(0, 0)).isZero();
    }
}
