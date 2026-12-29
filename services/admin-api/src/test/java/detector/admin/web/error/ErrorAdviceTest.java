package detector.admin.web.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.NotFoundException;
import detector.admin.application.port.ValidationException;
import detector.admin.web.PanelWebTest;
import jakarta.servlet.RequestDispatcher;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** web-errors: 422/409/404/503/500 jako strona albo toast htmx, zawsze z request_id, bez treści wyjątku 5xx. */
@WebMvcTest
@PanelWebTest
@Import(ErrorAdviceTest.Throwing.class)
class ErrorAdviceTest {

    @Controller
    static class Throwing {
        @GetMapping("/test/throw/{kind}")
        String fail(@PathVariable String kind) {
            throw switch (kind) {
                case "422" -> ValidationException.of("text", "TOO_LONG");
                case "409" -> new ConflictException(ConflictException.RUN_ACTIVE, "Uruchomienie 3 trwa");
                case "409x" -> new ConflictException("UNKNOWN_CODE", "?");
                case "404" -> new NotFoundException("Model", "9");
                case "503" -> new ViewUnavailableException("RunPort");
                default -> new IllegalStateException("tajny szczegół: tekst próbki");
            };
        }
    }

    @Autowired
    MockMvc mvc;

    private ResultActions call(String kind, boolean htmx) throws Exception {
        var request = get("/test/throw/" + kind);
        return mvc.perform(htmx ? request.header("HX-Request", "true") : request);
    }

    private static Document html(ResultActions result) throws Exception {
        return Jsoup.parse(result.andReturn().getResponse().getContentAsString());
    }

    @Test
    void validationIs422WithViolations() throws Exception {
        var doc = html(call("422", false).andExpect(status().isUnprocessableContent()));
        assertThat(doc.select("h1").text()).isEqualTo("✗ Niepoprawne dane.");
        assertThat(doc.select("main li").text()).isEqualTo("Pole text: TOO_LONG");
        assertThat(doc.select("nav")).as("strona błędu w układzie panelu").hasSize(1);
    }

    @Test
    void conflictIs409WithCodeSpecificMessageAndFallback() throws Exception {
        assertThat(html(call("409", false).andExpect(status().isConflict())).select("h1").text())
                .isEqualTo("✗ Uruchomienie już trwa.");
        assertThat(html(call("409x", false).andExpect(status().isConflict())).select("h1").text())
                .isEqualTo("✗ Konflikt stanu.");
    }

    @Test
    void notFoundAndUnknownRouteAre404() throws Exception {
        assertThat(html(call("404", false).andExpect(status().isNotFound())).select("h1").text())
                .isEqualTo("✗ Nie znaleziono.");
        assertThat(html(mvc.perform(get("/admin/nie-ma")).andExpect(status().isNotFound())).select("h1").text())
                .isEqualTo("✗ Nie znaleziono.");
    }

    @Test
    void missingPortIs503() throws Exception {
        assertThat(html(call("503", false).andExpect(status().isServiceUnavailable())).select("h1").text())
                .isEqualTo("✗ Widok chwilowo niedostępny.");
    }

    @Test
    void unexpectedErrorIs500WithRequestIdAndNoExceptionText() throws Exception {
        var result = call("boom", false).andExpect(status().isInternalServerError());
        String requestId = result.andReturn().getResponse().getHeader("X-Request-Id");
        var doc = html(result);

        assertThat(doc.select("h1").text()).isEqualTo("✗ Błąd panelu.");
        assertThat(doc.select("code").text()).isEqualTo(requestId);
        assertThat(doc.text()).doesNotContain("tajny", "tekst próbki", "IllegalStateException");
    }

    @Test
    void serverErrorLogHasTypeAndOriginButNoExceptionText() throws Exception {
        var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(ErrorAdvice.class);
        appender.start();
        logger.addAppender(appender);
        try {
            call("boom", false);
        } finally {
            logger.detachAppender(appender);
        }

        var event = appender.list.getLast();
        assertThat(event.getThrowableProxy()).as("bez stosu z komunikatem").isNull();
        assertThat(event.getFormattedMessage()).doesNotContain("tajny", "próbki");
        assertThat(event.getKeyValuePairs()).extracting(kv -> kv.key + "=" + kv.value)
                .contains("event=web_error", "exception_type=java.lang.IllegalStateException")
                .anyMatch(kv -> kv.startsWith("origin=detector.admin.web.error.ErrorAdviceTest$Throwing.fail:"))
                .noneMatch(kv -> kv.contains("tajny"));
    }

    @Test
    void originFallsBackToFirstFrameOrUnknown() {
        var noStack = new IllegalStateException();
        noStack.setStackTrace(new StackTraceElement[0]);
        assertThat(ErrorAdvice.origin(noStack)).isEqualTo("unknown");
        var library = new IllegalStateException();
        library.setStackTrace(new StackTraceElement[] {new StackTraceElement("org.lib.X", "run", "X.java", 7)});
        assertThat(ErrorAdvice.origin(library)).isEqualTo("org.lib.X.run:7");
    }

    @Test
    void htmxRequestGetsToastRetargetedToRegion() throws Exception {
        var result = call("409", true).andExpect(status().isConflict())
                .andExpect(header().string("HX-Retarget", "#toasts"))
                .andExpect(header().string("HX-Reswap", "beforeend"))
                .andExpect(header().string("Vary", "HX-Request"))
                .andExpect(header().string("Cache-Control", "no-store"));
        String body = result.andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("<html");
        var toast = Jsoup.parseBodyFragment(body).selectFirst(".toast");
        assertThat(toast.hasClass("toast--warn")).isTrue();
        assertThat(toast.attr("role")).isEqualTo("alert");
        assertThat(toast.select(".toast__symbol").text()).isEqualTo("⚠");
        assertThat(toast.text()).contains("Uruchomienie już trwa.", "Identyfikator żądania:");
    }

    @Test
    void htmxServerErrorToastIsDanger() throws Exception {
        var toast = Jsoup.parseBodyFragment(call("boom", true).andExpect(status().isInternalServerError())
                .andReturn().getResponse().getContentAsString()).selectFirst(".toast");
        assertThat(toast.hasClass("toast--danger")).isTrue();
        assertThat(toast.select(".toast__symbol").text()).isEqualTo("✗");
    }

    /** Błędy z filtrów (CSRF, limit żądania) kontener przekazuje na /error. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "403 | Odmowa dostępu.", "413 | Za duże żądanie.", "400 | Nie można obsłużyć żądania.",
            "500 | Błąd panelu.", "599 | Błąd panelu."})
    void errorsRaisedByFiltersGetThePanelPage(int code, String title) throws Exception {
        int expected = code == 599 ? 500 : code;
        var page = Jsoup.parse(mvc.perform(get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, code))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString());
        assertThat(page.select("h1").text()).isEqualTo("✗ " + title);

        var toast = Jsoup.parseBodyFragment(mvc.perform(get("/error").header("HX-Request", "true")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, code)).andExpect(status().is(expected))
                .andReturn().getResponse().getContentAsString());
        assertThat(toast.select(".toast strong").text()).isEqualTo(title);
    }

    @Test
    void errorAddressOpenedDirectlyIsNotFound() throws Exception {
        mvc.perform(get("/error")).andExpect(status().isNotFound());
    }

    @Test
    void wrongMethodKeepsItsClientStatus() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/test/throw/404"))
                .andExpect(status().isMethodNotAllowed());
    }
}
