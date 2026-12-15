package detector.admin.application.view;

/** Przedział kalibracji: średnia przewidywana i obserwowany odsetek tekstów AI. */
public record CalibrationBin(double from, double to, double meanPredicted, double observedRate, int n) {
}
