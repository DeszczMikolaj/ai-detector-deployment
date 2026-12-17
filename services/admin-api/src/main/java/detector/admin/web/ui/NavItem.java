package detector.admin.web.ui;

/** Pozycja nawigacji głównej; {@code current} ustawia {@code aria-current="page"}. */
public record NavItem(String label, String href, boolean current) {
}
