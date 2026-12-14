package detector.admin.web;

/** Stan strony logowania z parametrów przekierowań Spring Security (M08): błąd, wylogowanie, wygaśnięcie sesji. */
public record LoginView(boolean error, boolean logout, boolean expired) {
}
