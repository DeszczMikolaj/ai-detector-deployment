package detector.admin.application.view;

import java.util.List;

/**
 * Strona wyników.
 *
 * @param page  numer strony od 0
 * @param size  rozmiar strony (żądany, nie liczba elementów)
 * @param total liczba wszystkich elementów spełniających filtr
 * @param sort  zastosowane sortowanie, np. {@code createdAt,desc}
 */
public record PageOf<T>(List<T> items, int page, int size, long total, String sort) {

    public PageOf {
        items = List.copyOf(items);
        if (page < 0 || size < 1 || total < 0) {
            throw new IllegalArgumentException("page >= 0, size >= 1, total >= 0");
        }
    }

    /** Liczba stron (co najmniej 1, także dla pustego wyniku). */
    public int totalPages() {
        return (int) Math.max(1, (total + size - 1) / size);
    }

    public boolean hasNext() {
        return page + 1 < totalPages();
    }

    public boolean hasPrevious() {
        return page > 0;
    }
}
