package detector.admin.application.view;

/** Wynik bramki promocji (G1–G6); {@code rule} — opis reguły do wyświetlenia, przedział ufności opcjonalny. */
public record GateResult(String code, String label, String rule, Double championValue, Double challengerValue,
                         Double delta, Double ciLow, Double ciHigh, boolean passed, boolean blocking, String detail) {
}
