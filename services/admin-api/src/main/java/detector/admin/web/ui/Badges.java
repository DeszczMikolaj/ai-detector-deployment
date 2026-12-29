package detector.admin.web.ui;

import detector.admin.application.view.BatchState;
import detector.admin.application.view.CheckStatus;
import detector.admin.application.view.ModelStatus;
import detector.admin.application.view.SampleStatus;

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

    public static String sample(SampleStatus status) {
        return switch (status) {
            case PENDING -> "badge--warn";
            case VALIDATED -> "badge--ok";
            case REJECTED -> "badge--danger";
        };
    }

    public static String check(CheckStatus status) {
        return switch (status) {
            case PASSED -> "badge--ok";
            case FAILED -> "badge--danger";
            case WARNING -> "badge--warn";
            case PENDING -> "badge--neutral";
        };
    }

    public static String job(BatchState state) {
        return switch (state) {
            case SUCCEEDED -> "badge--ok";
            case FAILED -> "badge--danger";
            case STARTING, RUNNING -> "badge--running";
            case SUBMITTED, PENDING, RUNNABLE -> "badge--neutral";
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
