package detector.admin.application.port;

import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Stronicowanie i sortowanie — własny typ zamiast Spring Data, żeby porty nie zależały od warstwy danych.
 *
 * @param page numer strony od 0
 * @param size rozmiar strony, 1–{@value #MAX_SIZE}
 * @param sort {@code pole} albo {@code pole,asc|desc}; dozwolone pola wybiera port ({@link #requireSortIn(Set)})
 */
public record Pageable(int page, int size, String sort) {

    public static final int DEFAULT_SIZE = 25;
    public static final int MAX_SIZE = 100;
    private static final Pattern SORT = Pattern.compile("[a-zA-Z][a-zA-Z0-9]*(,(asc|desc))?");

    public Pageable {
        Objects.requireNonNull(sort, "sort");
        if (page < 0) {
            throw ValidationException.of("page", "OUT_OF_RANGE");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw ValidationException.of("size", "OUT_OF_RANGE");
        }
        if (!SORT.matcher(sort).matches()) {
            throw ValidationException.of("sort", "INVALID");
        }
    }

    /** Pierwsza strona o domyślnym rozmiarze. */
    public static Pageable first(String sort) {
        return new Pageable(0, DEFAULT_SIZE, sort);
    }

    /** Pole sortowania bez kierunku. */
    public String sortField() {
        int comma = sort.indexOf(',');
        return comma < 0 ? sort : sort.substring(0, comma);
    }

    /** {@code true} dla {@code pole,desc}; domyślnie rosnąco. */
    public boolean descending() {
        return sort.endsWith(",desc");
    }

    /** Indeks pierwszego elementu strony. */
    public long offset() {
        return (long) page * size;
    }

    /** Odrzuca sortowanie spoza białej listy portu (422), np. kolumnę spoza indeksu. */
    public Pageable requireSortIn(Set<String> allowed) {
        if (!allowed.contains(sortField())) {
            throw ValidationException.of("sort", "NOT_ALLOWED");
        }
        return this;
    }
}
