package detector.admin.web.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Filtry HTTP panelu: identyfikator żądania, linia logu bez parametrów i treści, nagłówki bezpieczeństwa. */
class HttpFiltersTest {

    private static final Instant NOW = Instant.parse("2026-12-14T08:00:00Z");

    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final Logger accessLog = (Logger) LoggerFactory.getLogger("detector.admin.web.access");
    private MockMvc mvc;

    @RestController
    static class Probe {
        static String mdcSeen;

        @GetMapping("/probe/{id}")
        String probe(@PathVariable String id) {
            mdcSeen = MDC.get(RequestIdFilter.MDC_KEY);
            return "ok";
        }

        @GetMapping("/boom")
        String boom() {
            throw new IllegalStateException("boom");
        }
    }

    @BeforeEach
    void setUp() {
        appender.start();
        accessLog.addAppender(appender);
        var requestIds = new RequestIdFilter(Clock.fixed(NOW, ZoneOffset.UTC), new Random(7));
        mvc = MockMvcBuilders.standaloneSetup(new Probe())
                .addFilters(requestIds, new SecurityHeadersFilter())
                .build();
    }

    @AfterEach
    void tearDown() {
        accessLog.detachAppender(appender);
    }

    private Map<String, Object> lastLogFields() {
        return appender.list.getLast().getKeyValuePairs().stream()
                .collect(Collectors.toMap(kv -> kv.key, kv -> kv.value));
    }

    @Test
    void generatesUuidV7WhenClientSendsNone() throws Exception {
        var result = mvc.perform(get("/probe/5")).andExpect(status().isOk()).andReturn();

        UUID id = UUID.fromString(result.getResponse().getHeader(RequestIdFilter.HEADER));
        assertThat(id.version()).isEqualTo(7);
        assertThat(id.getMostSignificantBits() >>> 16).isEqualTo(NOW.toEpochMilli());
        assertThat(Probe.mdcSeen).isEqualTo(id.toString());
        assertThat(MDC.get(RequestIdFilter.MDC_KEY)).as("MDC wyczyszczone po żądaniu").isNull();
    }

    @Test
    void keepsValidClientIdAndReplacesInvalidOne() throws Exception {
        mvc.perform(get("/probe/5").header(RequestIdFilter.HEADER, "0193C1A2-7B3C-7DEF-8123-456789ABCDEF"))
                .andExpect(header().string(RequestIdFilter.HEADER, "0193c1a2-7b3c-7def-8123-456789abcdef"));

        var replaced = mvc.perform(get("/probe/5").header(RequestIdFilter.HEADER, "tekst klienta"))
                .andReturn().getResponse().getHeader(RequestIdFilter.HEADER);
        assertThat(replaced).isNotEqualTo("tekst klienta");
        assertThat(UUID.fromString(replaced).version()).isEqualTo(7);
    }

    @Test
    void logsRoutePatternStatusAndDurationButNeverPathValuesOrQuery() throws Exception {
        mvc.perform(get("/probe/12345").queryParam("text", "poufny tekst próbki"));

        var fields = lastLogFields();
        assertThat(fields).containsEntry("event", "http_request").containsEntry("route", "/probe/{id}")
                .containsEntry("status", 200).containsEntry("http_method", "GET").containsEntry("htmx", false)
                .containsKey("duration_ms");
        assertThat(appender.list.getLast().getFormattedMessage()).isEqualTo("GET /probe/{id} 200")
                .doesNotContain("12345", "poufny");
    }

    @Test
    void logsUnmatchedRouteAndFailureAs500() throws Exception {
        mvc.perform(get("/nie-ma").header("HX-Request", "true"));
        assertThat(lastLogFields()).containsEntry("route", RequestIdFilter.UNMATCHED_ROUTE)
                .containsEntry("status", 404).containsEntry("htmx", true);

        assertThatThrownBy(() -> mvc.perform(get("/boom"))).hasRootCauseInstanceOf(IllegalStateException.class);
        assertThat(lastLogFields()).containsEntry("route", "/boom").containsEntry("status", 500);
    }

    @Test
    void setsSecurityHeadersAndNoStore() throws Exception {
        mvc.perform(get("/probe/1"))
                .andExpect(header().string("Content-Security-Policy", SecurityHeadersFilter.CONTENT_SECURITY_POLICY))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "same-origin"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().exists("Permissions-Policy"));
        assertThat(SecurityHeadersFilter.CONTENT_SECURITY_POLICY)
                .contains("default-src 'none'", "script-src 'self'", "frame-ancestors 'none'")
                .doesNotContain("unsafe-inline", "unsafe-eval", "http:", "https:");
    }

    @Test
    void requestIdIsReadableFromRequest() {
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        assertThat(RequestIdFilter.of(request)).isNull();
        request.setAttribute(RequestIdFilter.ATTRIBUTE, "abc");
        assertThat(RequestIdFilter.of(request)).isEqualTo("abc");
    }
}
