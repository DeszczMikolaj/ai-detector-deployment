package detector.admin.web.ui;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Dane wspólne wszystkich stron panelu: teksty, oznaczenie środowiska, token CSRF, nawigacja i identyfikator żądania
 * (pokazywany na stronach błędów). Dokładany do modelu przez {@link LayoutAdvice} jako {@code layout}.
 */
public record LayoutContext(Texts texts, String environmentLabel, Optional<CsrfMeta> csrf, List<NavItem> nav,
                            String requestId) {

    public LayoutContext {
        Objects.requireNonNull(texts, "texts");
        Objects.requireNonNull(environmentLabel, "environmentLabel");
        Objects.requireNonNull(csrf, "csrf");
        nav = List.copyOf(nav);
    }

    /** Skrót do katalogu komunikatów w szablonach: {@code layout.t("login.title")}. */
    public String t(String key, Object... args) {
        return texts.get(key, args);
    }

    /** Polska nazwa cechy z katalogu ({@code feature.<kod>}); cecha spoza schematu — jej kod. */
    public String featureLabel(String code) {
        return texts.find("feature." + code).orElse(code);
    }
}
