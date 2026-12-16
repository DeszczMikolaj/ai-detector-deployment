package detector.admin.web.ui;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.util.UriUtils;

/**
 * Adres strony panelu z parametrami filtra: wartości kodowane w całości ({@code UriUtils.encode} — także {@code &},
 * {@code =}, {@code +}), puste pomijane, kolejność jak dodawanie. Filtry to dane administratora (status, domena),
 * nigdy tekst próbki ani klienta.
 */
public final class QueryString {

    private final String path;
    private final List<String> params = new ArrayList<>();

    private QueryString(String path) {
        this.path = path;
    }

    public static QueryString of(String path) {
        return new QueryString(path);
    }

    public QueryString add(String name, Object value) {
        if (value != null && !value.toString().isBlank()) {
            params.add(name + "=" + UriUtils.encode(value.toString().strip(), StandardCharsets.UTF_8));
        }
        return this;
    }

    /** Numer strony tylko, gdy nie jest pierwszą (krótsze adresy, jeden adres pierwszej strony). */
    public QueryString page(int page) {
        return page > 0 ? add("page", page) : this;
    }

    @Override
    public String toString() {
        return params.isEmpty() ? path : path + "?" + String.join("&", params);
    }
}
