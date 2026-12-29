package detector.admin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Układ stron panelu i strona logowania: struktura, dostępność, CSP bez wyjątków, CSRF, konfiguracja htmx. Strony
 * działają za Spring Security (M08) jako zalogowany administrator; logowanie i blokadę testuje
 * {@code SecurityIntegrationTest}.
 */
@WebMvcTest
@PanelWebTest
@Import(StubOverviewPort.class)
class WebPagesTest {

    @Autowired
    MockMvc mvc;

    private Document page(MockHttpServletRequestBuilder request) throws Exception {
        var response = mvc.perform(request).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().exists("X-Request-Id"))
                .andReturn().getResponse();
        assertThat(response.getContentType()).startsWith("text/html");
        return Jsoup.parse(response.getContentAsString());
    }

    private static void assertNoInlineCode(Document doc) {
        assertThat(doc.select("[style]")).as("atrybuty style=").isEmpty();
        assertThat(doc.select("style")).as("elementy <style>").isEmpty();
        assertThat(doc.select("script:not([src])")).as("skrypty inline").isEmpty();
        assertThat(doc.getAllElements().stream().flatMap(e -> e.attributes().asList().stream())
                .filter(a -> a.getKey().startsWith("on") || a.getKey().startsWith("hx-on"))).as("obsługa zdarzeń inline")
                .isEmpty();
        assertThat(doc.select("script[src], link[href]")).allSatisfy(e ->
                assertThat(e.attr("src") + e.attr("href")).startsWith("/assets/"));
    }

    @Test
    void layoutHasLanguageEnvironmentNavigationAndOwnAssets() throws Exception {
        Document doc = page(get("/admin"));

        assertThat(doc.select("html").attr("lang")).isEqualTo("pl");
        assertThat(doc.title()).isEqualTo("Przegląd stanu · Plaudit · panel administratora");
        assertThat(doc.select("header .micro-label").text()).isEqualTo("Plaudit · panel administratora");
        assertThat(doc.select(".badge--env").text()).isEqualTo("DEV");
        assertThat(doc.select("nav[aria-label] a[aria-current=page]").text()).isEqualTo("Przegląd");
        assertThat(doc.select("a[href=#main]")).hasSize(1);
        assertThat(doc.select("main#main h1").text()).isEqualTo("Przegląd stanu");
        assertThat(doc.select("#toasts[role=status][aria-live=polite]")).hasSize(1);
        assertThat(doc.select("script[src]").eachAttr("src"))
                .containsExactly("/assets/htmx-2.0.11.min.js", "/assets/admin.js");
        assertThat(doc.select("script[src]")).allMatch(s -> s.hasAttr("defer"));
        assertNoInlineCode(doc);
    }

    @Test
    void htmxIsHardened() throws Exception {
        Document doc = page(get("/login"));

        var config = JsonMapper.builder().build().readTree(doc.select("meta[name=htmx-config]").attr("content"));
        assertThat(config.get("selfRequestsOnly").asBoolean()).isTrue();
        assertThat(config.get("allowEval").asBoolean()).isFalse();
        assertThat(config.get("allowScriptTags").asBoolean()).isFalse();
        assertThat(config.get("includeIndicatorStyles").asBoolean()).as("htmx nie wstrzykuje <style>").isFalse();
        assertThat(config.get("historyCacheSize").asInt()).as("treść stron nie trafia do localStorage").isZero();
        var errors = config.get("responseHandling").get(2);
        assertThat(errors.get("code").asString()).isEqualTo("[45]..");
        assertThat(errors.get("swap").asBoolean()).as("toast błędu 4xx/5xx jest podmieniany").isTrue();
        assertThat(errors.get("error").asBoolean()).isTrue();
        assertThat(config.get("responseHandling").get(0).get("swap").asBoolean()).as("204 bez podmiany").isFalse();
    }

    @Test
    void csrfTokenFromSecurityGoesToMetaAndForm() throws Exception {
        Document doc = page(get("/login"));

        assertThat(doc.select("meta[name=_csrf_header]").attr("content")).isEqualTo("X-CSRF-TOKEN");
        assertThat(doc.select("meta[name=_csrf]").attr("content")).isNotBlank();
        assertThat(doc.select("form input[type=hidden][name=_csrf]").val()).isNotBlank();
    }

    /** S7: wylogowanie bez JavaScriptu — POST /logout z tokenem CSRF; strona logowania go nie ma. */
    @Test
    void panelPagesHaveALogoutFormWithTheCsrfToken() throws Exception {
        Document doc = page(get("/admin"));

        var form = doc.selectFirst("header form[action=/logout]");
        assertThat(form).isNotNull();
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.select("input[type=hidden][name=_csrf]").val()).isNotBlank();
        assertThat(form.select("button[type=submit]").text()).isEqualTo("Wyloguj");
        assertThat(form.select("[hx-post], [hx-boost]")).isEmpty();
        assertThat(page(get("/login")).select("form[action=/logout]")).isEmpty();
    }

    /** Bez ikony przeglądarka pyta o /favicon.ico, a Spring Security wraca tam po zalogowaniu zamiast do panelu. */
    @Test
    void loginPageHasItsOwnIcon() throws Exception {
        Document doc = page(get("/login"));

        mvc.perform(get(doc.select("link[rel=icon]").attr("href"))).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/svg+xml"));
    }

    @Test
    void loginFormMatchesSpringSecurityDefaults() throws Exception {
        Document doc = page(get("/login"));

        var form = doc.selectFirst("form");
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.attr("action")).isEqualTo("/login");
        assertThat(form.select("label[for=username]").text()).isEqualTo("Login");
        assertThat(form.select("input#username[name=username][autocomplete=username][required]")).hasSize(1);
        assertThat(form.select("input#password[name=password][type=password][autocomplete=current-password]"))
                .hasSize(1);
        assertThat(doc.select("header .micro-label").text()).isEqualTo("Plaudit · panel administratora");
        assertThat(doc.select("nav")).as("bez nawigacji przed zalogowaniem").isEmpty();
        assertThat(doc.select("[role=alert]")).isEmpty();
        assertNoInlineCode(doc);
    }

    @Test
    void assetsAreServedWithRevalidationAndNoSniff() throws Exception {
        mvc.perform(get("/assets/admin.js")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().exists("Last-Modified"));
    }

    @Test
    void loginShowsErrorExpiryAndLogoutMessagesWithSymbols() throws Exception {
        assertThat(page(get("/login").queryParam("error", "")).select("[role=alert]").text())
                .isEqualTo("✗ Nieprawidłowy login lub hasło.");
        assertThat(page(get("/login").queryParam("expired", "")).select("[role=status]").text())
                .startsWith("⚠ Sesja wygasła po 30 minutach");
        assertThat(page(get("/login").queryParam("logout", "")).select("[role=status]").text())
                .isEqualTo("✓ Wylogowano.");
        assertThat(page(get("/login").queryParam("locked", "")).select("[role=alert]").text())
                .startsWith("✗ Zbyt wiele nieudanych prób logowania.");
    }
}
