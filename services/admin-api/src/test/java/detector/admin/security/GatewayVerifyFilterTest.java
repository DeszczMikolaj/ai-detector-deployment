package detector.admin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Sekret bramy X-Gateway-Verify (ADR-0027 pkt 3c, #46): 403 z pominięciem bramy, X-Forwarded-* tylko po sekrecie. */
class GatewayVerifyFilterTest {

    static final String SECRET = "sekret-bramy-aktualny";
    static final String NEXT = "sekret-bramy-nastepny";

    @RestController
    static class Probe {
        @GetMapping("/models")
        String models(HttpServletRequest request) {
            return request.getRemoteAddr() + " " + request.getScheme() + " " + request.getServerName();
        }

        @PostMapping("/login")
        String login() {
            return "login";
        }

        @GetMapping({"/actuator/health", "/actuator/health/liveness"})
        String health() {
            return "UP";
        }
    }

    private static MockMvc mvc(boolean enabled, String... secrets) {
        return MockMvcBuilders.standaloneSetup(new Probe())
                .addFilters(new GatewayVerifyFilter(new GatewayProperties(enabled, List.of(secrets))))
                .build();
    }

    @Test
    void requestsWithoutTheGatewaySecretAreForbidden() throws Exception {
        MockMvc mvc = mvc(true, SECRET);
        mvc.perform(get("/models")).andExpect(status().isForbidden()).andExpect(content().string("Forbidden"));
        mvc.perform(get("/models").header(GatewayVerifyFilter.HEADER, "zly")).andExpect(status().isForbidden());
        mvc.perform(get("/models").header(GatewayVerifyFilter.HEADER, "")).andExpect(status().isForbidden());
        mvc.perform(post("/login").header(GatewayVerifyFilter.HEADER, SECRET + "x")).andExpect(status().isForbidden());
        mvc.perform(get("/models").header(GatewayVerifyFilter.HEADER, SECRET)).andExpect(status().isOk());
    }

    @Test
    void bothValuesWorkDuringRotation() throws Exception {
        MockMvc mvc = mvc(true, SECRET, NEXT);
        mvc.perform(get("/models").header(GatewayVerifyFilter.HEADER, SECRET)).andExpect(status().isOk());
        mvc.perform(get("/models").header(GatewayVerifyFilter.HEADER, NEXT)).andExpect(status().isOk());
    }

    @Test
    void forwardedHeadersAreTrustedOnlyBehindTheGateway() throws Exception {
        mvc(true, SECRET).perform(get("/models").header(GatewayVerifyFilter.HEADER, SECRET)
                        .header("X-Forwarded-For", "203.0.113.7")
                        .header("X-Forwarded-Proto", "https")
                        .header("X-Forwarded-Host", "admin.plai-detektor.workers.dev"))
                .andExpect(content().string("203.0.113.7 https admin.plai-detektor.workers.dev"));

        // Bez bramy (lokalnie) nagłówki od klienta nie zmieniają adresu — blokady (login, IP) nie da się nimi oszukać.
        mvc(false).perform(get("/models").header("X-Forwarded-For", "203.0.113.7"))
                .andExpect(content().string("127.0.0.1 http localhost"));
    }

    @Test
    void healthStatusStaysAvailableForDeployButOnlyOnPlainPaths() throws Exception {
        MockMvc mvc = mvc(true, SECRET);
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/../../models")).andExpect(status().isForbidden());
        mvc.perform(get("/actuator/health;x=1")).andExpect(status().isForbidden());
    }

    @Test
    void disabledGatewayLetsEverythingThrough() throws Exception {
        mvc(false).perform(get("/models")).andExpect(status().isOk());
    }

    @Test
    void enabledGatewayNeedsOneOrTwoSecrets() {
        assertThatThrownBy(() -> new GatewayProperties(true, List.of())).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new GatewayProperties(true, List.of(" ", ""))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new GatewayProperties(true, List.of("a", "b", "c")))
                .isInstanceOf(IllegalStateException.class);
        assertThat(new GatewayProperties(false, null).secrets()).isEmpty();
        assertThat(new GatewayProperties(true, List.of(" a ", "b")).secrets()).containsExactly("a", "b");
    }
}
