package detector.admin.application.view;

/** Macierz pomyłek modelu przy progu z raportu. */
public record ConfusionMatrix(String modelVersion, double threshold, int tn, int fp, int fn, int tp) {
}
