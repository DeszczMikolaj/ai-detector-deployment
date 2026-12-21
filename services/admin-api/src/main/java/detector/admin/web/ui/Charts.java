package detector.admin.web.ui;

import detector.admin.application.view.CalibrationBin;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Współrzędne prostych wykresów SVG w szablonach (bez JavaScriptu, zgodne z CSP). Wykres jest tylko obrazem — ten sam
 * zestaw danych zawsze stoi obok jako tabela, więc SVG ma {@code aria-hidden}.
 */
public final class Charts {

    /** Pole wykresu w jednostkach {@code viewBox}: 0–100 w obu osiach, oś Y rośnie w górę. */
    public static final int SIZE = 100;

    private Charts() {
    }

    /**
     * Punkty linii kalibracji ({@code points} elementu {@code <polyline>}): x = średni wynik, y = odsetek tekstów AI.
     * Puste przedziały (bez wartości) są pomijane.
     */
    public static String calibrationPoints(List<CalibrationBin> bins) {
        return bins.stream()
                .filter(b -> !Double.isNaN(b.meanPredicted()) && !Double.isNaN(b.observedRate()))
                .map(b -> coordinate(b.meanPredicted()) + "," + coordinate(1 - b.observedRate()))
                .collect(Collectors.joining(" "));
    }

    /** Udział wartości w sumie wiersza macierzy (0 przy pustym wierszu). */
    public static double share(int value, int otherInRow) {
        int total = value + otherInRow;
        return total == 0 ? 0 : (double) value / total;
    }

    private static String coordinate(double probability) {
        double clamped = Math.max(0, Math.min(1, probability));
        return String.format(Locale.ROOT, "%.1f", clamped * SIZE);
    }
}
