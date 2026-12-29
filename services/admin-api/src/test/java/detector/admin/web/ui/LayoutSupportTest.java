package detector.admin.web.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;

/** Nawigacja, token CSRF z atrybutu żądania, ustawienia widoków i katalog komunikatów. */
class LayoutSupportTest {

    @ParameterizedTest
    @CsvSource({"/,/,true", "/admin,/,false", "/admin,/admin,true", "/admin/models,/admin,false",
            "/admin/promotions/3,/admin/models,false", "/admin/models/v2,/admin/models,true",
            "/administrator,/admin,false", ",/admin,false"})
    void currentNavItemMatchesPathOrSubpath(String path, String href, boolean current) {
        assertThat(Navigation.isCurrent(path, href)).isEqualTo(current);
    }

    @Test
    void csrfAttributeWithoutTokenMethodsIsAnError() {
        var request = new MockHttpServletRequest();
        request.setAttribute(CsrfMeta.REQUEST_ATTRIBUTE, "nie token");

        assertThatThrownBy(() -> CsrfMeta.from(request)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("java.lang.String");
    }

    public static final class BlankToken {
        public String getHeaderName() {
            return "X-CSRF-TOKEN";
        }

        public String getParameterName() {
            return "_csrf";
        }

        public String getToken() {
            return " ";
        }
    }

    @Test
    void blankCsrfTokenIsRejected() {
        var request = new MockHttpServletRequest();
        request.setAttribute(CsrfMeta.REQUEST_ATTRIBUTE, new BlankToken());

        assertThatThrownBy(() -> CsrfMeta.from(request)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void environmentLabelIsShortAndPresent() {
        assertThat(new UiProperties("DEV").environmentLabel()).isEqualTo("DEV");
        assertThatThrownBy(() -> new UiProperties(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UiProperties("BARDZO-DLUGIE-ŚRODOWISKO"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyTheLongestMatchingNavItemIsCurrent() {
        var source = new StaticMessageSource();
        for (String key : new String[] {"nav.overview", "nav.samples", "nav.models", "nav.runs",
                "nav.generators", "nav.releases", "nav.audit"}) {
            source.addMessage(key, Texts.POLISH, key);
        }
        var texts = new Texts(source);

        assertThat(Navigation.forPath("/admin/models/v2", texts)).filteredOn(NavItem::current)
                .extracting(NavItem::href).containsExactly("/admin/models");
        assertThat(Navigation.forPath("/admin", texts)).filteredOn(NavItem::current)
                .extracting(NavItem::href).containsExactly("/admin");
        assertThat(Navigation.forPath("/login", texts)).noneMatch(NavItem::current);
        texts.find("brak.klucza").ifPresent(v -> {
            throw new AssertionError("find nie zgłasza braku klucza wyjątkiem: " + v);
        });
    }

    @Test
    void textsAreReadInPolishAndLayoutDelegatesToThem() {
        var source = new StaticMessageSource();
        source.addMessage("hello", Texts.POLISH, "Dzień dobry, {0}");
        var texts = new Texts(source);
        var layout = new LayoutContext(texts, "DEV", java.util.Optional.empty(), java.util.List.of(), "id");

        assertThat(layout.t("hello", "Piotr")).isEqualTo("Dzień dobry, Piotr");
        assertThatThrownBy(() -> texts.get("brak.klucza"))
                .isInstanceOf(org.springframework.context.NoSuchMessageException.class);
    }
}
