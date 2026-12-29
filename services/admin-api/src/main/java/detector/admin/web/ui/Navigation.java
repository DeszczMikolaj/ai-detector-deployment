package detector.admin.web.ui;

import java.util.Comparator;
import java.util.List;

/**
 * Nawigacja główna. Pozycje dochodzą razem z widokami (P06 modele, generatory, audyt; P08 próbki; P10 uruchomienia),
 * żeby menu nie prowadziło do stron, których jeszcze nie ma.
 */
final class Navigation {

    /** Klucz komunikatu i adres; pozycja pasuje, gdy ścieżka żądania jest równa adresowi albo pod nim leży. */
    private record Entry(String messageKey, String href) {
    }

    private static final String ROOT = "/admin";

    private static final List<Entry> ITEMS = List.of(
            new Entry("nav.overview", "/admin"),
            new Entry("nav.samples", "/admin/samples"),
            new Entry("nav.models", "/admin/models"),
            new Entry("nav.runs", "/admin/runs"),
            new Entry("nav.generators", "/admin/generators"),
            new Entry("nav.releases", "/admin/releases"),
            new Entry("nav.audit", "/admin/audit"));

    private Navigation() {
    }

    /** Bieżąca jest jedna pozycja — najdłuższy pasujący adres ({@code /admin/models/v2} to „Modele”, nie „Przegląd”). */
    static List<NavItem> forPath(String path, Texts texts) {
        String current = ITEMS.stream().map(Entry::href).filter(href -> isCurrent(path, href))
                .max(Comparator.comparingInt(String::length)).orElse(null);
        return ITEMS.stream()
                .map(e -> new NavItem(texts.get(e.messageKey()), e.href(), e.href().equals(current)))
                .toList();
    }

    static boolean isCurrent(String path, String href) {
        if (path == null) {
            return false;
        }
        if ("/".equals(href) || ROOT.equals(href)) {
            // Strona główna panelu (przegląd) jest bieżąca tylko pod własnym adresem, nie dla każdej podstrony.
            return href.equals(path);
        }
        return path.equals(href) || path.startsWith(href + "/");
    }
}
