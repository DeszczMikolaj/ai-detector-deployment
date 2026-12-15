package detector.admin.application.view;

import java.util.List;

/** Krzywe kalibracji obu modeli i ich ECE. */
public record Calibration(List<CalibrationBin> champion, List<CalibrationBin> challenger, double eceChampion,
                          double eceChallenger) {

    public Calibration {
        champion = List.copyOf(champion);
        challenger = List.copyOf(challenger);
    }
}
