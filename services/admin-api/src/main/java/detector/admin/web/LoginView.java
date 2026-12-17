package detector.admin.web;

/**
 * Stan strony logowania z parametrów przekierowań Spring Security (M08): błąd, blokada po nieudanych próbach (WF-A-01),
 * wylogowanie, wygaśnięcie sesji.
 */
public record LoginView(boolean error, boolean locked, boolean logout, boolean expired) {
}
