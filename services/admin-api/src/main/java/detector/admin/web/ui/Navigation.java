package detector.admin.web.ui;

import java.util.List;

/**
 * Nawigacja główna. Pozycje dochodzą razem z widokami (P06 modele, P08 próbki, P10 uruchomienia), żeby menu nie
 * prowadziło do stron, których jeszcze nie ma.
 */
final class Navigation {

    /** Klucz komunikatu i adres; pozycja jest bieżąca, gdy ścieżka żądania jest równa adresowi albo pod nim leży. */
    private record Entry(String messageKey, String href) {
    }

    private static final List<Entry> ITEMS = List.of(
            new Entry("nav.overview", "/"),
            new Entry("nav.releases", "/admin/releases"));

    private Navigation() {
    }

    static List<NavItem> forPath(String path, Texts texts) {
        return ITEMS.stream().map(e -> new NavItem(texts.get(e.messageKey()), e.href(), isCurrent(path, e.href()))).toList();
    }

    static boolean isCurrent(String path, String href) {
        if (path == null) {
            return false;
        }
        if ("/".equals(href)) {
            return "/".equals(path);
        }
        return path.equals(href) || path.startsWith(href + "/");
    }
}
