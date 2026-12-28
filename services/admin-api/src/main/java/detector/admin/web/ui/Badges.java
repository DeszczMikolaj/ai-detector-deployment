package detector.admin.web.ui;

import detector.admin.application.view.ModelStatus;

/**
 * Wygląd odznak statusów: klasa CSS z systemu projektowego. Status przychodzi gotowy z portu — to tylko przypisanie
 * stylu, nie interpretacja wyników. Symbol i słowo są w katalogu komunikatów (kolor nigdy nie jest jedynym nośnikiem).
 */
public final class Badges {

    private Badges() {
    }

    public static String model(ModelStatus status) {
        return switch (status) {
            case CHAMPION -> "badge--ok";
            case CHALLENGER -> "badge--running";
            case ARCHIVED -> "badge--neutral";
            case REJECTED -> "badge--danger";
        };
    }

    /** Bramka spełniona / niespełniona; niespełniona bramka informacyjna jest ostrzeżeniem, nie błędem. */
    public static String gate(boolean passed, boolean blocking) {
        if (passed) {
            return "badge--ok";
        }
        return blocking ? "badge--danger" : "badge--warn";
    }
}
