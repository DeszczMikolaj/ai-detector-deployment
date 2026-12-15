package detector.admin.application.view;

/** Warunek startu uruchomienia (np. liczba próbek, brak innego aktywnego uruchomienia). */
public record Precondition(String code, String label, boolean met, String detail) {
}
