package detector.admin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.audit.CurrentActor;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Bezpieczeństwo panelu (M08) na prawdziwej bazie: logowanie formularzem z Argon2id, blokada (login, IP) w
 * {@code core.login_attempt}, CSRF, sesja i htmx, nagłówki bez duplikatów, ciasteczko sesji, aktor operacji i polecenie
 * zakładania kont. Każdy test ma własny login, więc liczniki blokady się nie mieszają.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(PostgresContainerConfiguration.class)
class SecurityIntegrationTest {

    static final String PASSWORD = "poprawne-haslo-2026";
    static final AtomicInteger SEQUENCE = new AtomicInteger();

    @Autowired
    MockMvc mvc;

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder encoder;

    @Autowired
    CurrentActor currentActor;

    @Value("${local.server.port}")
    int port;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private String newAdmin() throws Exception {
        String username = "admin-" + SEQUENCE.incrementAndGet();
        try (Connection connection = dataSource.getConnection()) {
            AdminAccounts.create(connection, username, encoder.encode(PASSWORD));
        }
        return username;
    }

    private static RequestPostProcessor from(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private ResultActions login(String username, String password, String ip) throws Exception {
        return mvc.perform(post("/login").param("username", username).param("password", password)
                .with(csrf()).with(from(ip)));
    }

    private Integer failedCount(String username, String ip) {
        List<Integer> counts = jdbc.queryForList("SELECT failed_count FROM core.login_attempt "
                + "WHERE username_lower = lower(?) AND ip = CAST(? AS inet)", Integer.class, username, ip);
        return counts.isEmpty() ? null : counts.getFirst();
    }

    // ---------- logowanie i blokada (WF-A-01, U-07) ----------

    @Test
    void validLoginAuthenticatesStoresArgon2idAndRecordsLastLogin() throws Exception {
        String username = newAdmin();

        login(username, PASSWORD, "10.0.0.1").andExpect(redirectedUrl("/")).andExpect(authenticated()
                .withUsername(username).withRoles("ADMIN"));

        assertThat(jdbc.queryForObject("SELECT password_hash FROM core.app_user WHERE username = ?", String.class,
                username)).startsWith("$argon2id$v=19$m=19456,t=2,p=1$");
        assertThat(jdbc.queryForObject("SELECT last_login_at IS NOT NULL FROM core.app_user WHERE username = ?",
                Boolean.class, username)).isTrue();
    }

    @Test
    void loginIsCaseInsensitiveForUsername() throws Exception {
        String username = newAdmin();
        login(username.toUpperCase(), PASSWORD, "10.0.0.2").andExpect(redirectedUrl("/"));
    }

    @Test
    void fiveFailuresLockThePairEvenForTheRightPassword() throws Exception {
        String username = newAdmin();
        for (int i = 0; i < LoginAttempts.MAX_FAILURES; i++) {
            login(username, "zle-haslo-" + i, "10.0.1.1").andExpect(redirectedUrl("/login?error"))
                    .andExpect(unauthenticated());
        }
        assertThat(failedCount(username, "10.0.1.1")).isEqualTo(LoginAttempts.MAX_FAILURES);

        login(username, PASSWORD, "10.0.1.1").andExpect(redirectedUrl("/login?locked")).andExpect(unauthenticated());
        // Blokada dotyczy pary (login, IP): ten sam login z innego adresu loguje się normalnie.
        login(username, PASSWORD, "10.0.1.2").andExpect(redirectedUrl("/")).andExpect(authenticated());
    }

    @Test
    void lockExpiresAfterItsTimeAndSuccessClearsTheCounter() throws Exception {
        String username = newAdmin();
        for (int i = 0; i < LoginAttempts.MAX_FAILURES; i++) {
            login(username, "zle", "10.0.2.1");
        }
        jdbc.update("UPDATE core.login_attempt SET window_start = now() - interval '20 minutes', "
                + "locked_until = now() - interval '1 minute' WHERE username_lower = ?", username);

        login(username, PASSWORD, "10.0.2.1").andExpect(redirectedUrl("/")).andExpect(authenticated());
        assertThat(failedCount(username, "10.0.2.1")).isNull();
    }

    @Test
    void failuresOutsideTheWindowStartANewCount() throws Exception {
        String username = newAdmin();
        login(username, "zle", "10.0.3.1");
        login(username, "zle", "10.0.3.1");
        jdbc.update("UPDATE core.login_attempt SET window_start = now() - interval '16 minutes' "
                + "WHERE username_lower = ?", username);

        login(username, "zle", "10.0.3.1");
        assertThat(failedCount(username, "10.0.3.1")).isEqualTo(1);
    }

    @Test
    void unknownLoginIsCountedAndAnsweredLikeAWrongPassword() throws Exception {
        String unknown = "nie-ma-takiego-" + SEQUENCE.incrementAndGet();
        login(unknown, PASSWORD, "10.0.4.1").andExpect(redirectedUrl("/login?error"));
        assertThat(failedCount(unknown, "10.0.4.1")).isEqualTo(1);
    }

    @Test
    void disabledAccountCannotLogInAndLooksLikeAWrongPassword() throws Exception {
        String username = newAdmin();
        jdbc.update("UPDATE core.app_user SET enabled = false WHERE username = ?", username);
        login(username, PASSWORD, "10.0.5.1").andExpect(redirectedUrl("/login?error")).andExpect(unauthenticated());
    }

    @Test
    void overlongInputIsRejectedBeforeHashing() throws Exception {
        String username = newAdmin();
        login("a".repeat(AdminAccounts.MAX_USERNAME + 1), PASSWORD, "10.0.6.1")
                .andExpect(redirectedUrl("/login?error"));
        login(username, "x".repeat(AdminAccounts.MAX_PASSWORD + 1), "10.0.6.1")
                .andExpect(redirectedUrl("/login?error"));
        assertThat(failedCount(username, "10.0.6.1")).isEqualTo(1);
    }

    @Test
    void loginWithoutValidCsrfTokenIsRejected() throws Exception {
        String username = newAdmin();
        // Bez tokenu i bez sesji (np. formularz otwarty dłużej niż sesja): jak wygasła sesja — z powrotem na logowanie.
        mvc.perform(post("/login").param("username", username).param("password", PASSWORD))
                .andExpect(redirectedUrl("/login?expired")).andExpect(unauthenticated());
        // Zły token: 403.
        mvc.perform(post("/login").param("username", username).param("password", PASSWORD)
                        .with(csrf().useInvalidToken()))
                .andExpect(status().isForbidden()).andExpect(unauthenticated());
    }

    // ---------- sesja, htmx, wylogowanie ----------

    @Test
    void pagesRequireLoginAndHtmxGetsRefreshInsteadOfRedirect() throws Exception {
        mvc.perform(get("/")).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/").header("HX-Request", "true"))
                .andExpect(status().isUnauthorized()).andExpect(header().string("HX-Refresh", "true"));
    }

    @Test
    void expiredSessionShowsExpiryMessage() throws Exception {
        RequestPostProcessor staleSession = request -> {
            request.setRequestedSessionId("wygasla-sesja");
            request.setRequestedSessionIdValid(false);
            return request;
        };
        mvc.perform(get("/").with(staleSession)).andExpect(redirectedUrl("/login?expired"));
        mvc.perform(get("/").header("HX-Request", "true").with(staleSession))
                .andExpect(status().isUnauthorized()).andExpect(header().string("HX-Refresh", "true"));
    }

    @Test
    void logoutRedirectsToLoginPage() throws Exception {
        mvc.perform(post("/logout").with(csrf()).with(user("admin").roles("ADMIN")))
                .andExpect(redirectedUrl("/login?logout")).andExpect(unauthenticated());
    }

    @Test
    void publicPathsAndHealthStatusWithoutDetails() throws Exception {
        mvc.perform(get("/login")).andExpect(status().isOk());
        mvc.perform(get("/assets/admin.js")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").exists())
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void securityHeadersComeOnlyFromThePanelFilter() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(header().stringValues("X-Frame-Options", "DENY"))
                .andExpect(header().stringValues("Cache-Control", "no-store"))
                .andExpect(header().doesNotExist("X-XSS-Protection"));
    }

    @Test
    void sessionCookieIsHttpOnlySecureAndStrict() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/login")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().allValues("Set-Cookie")).anySatisfy(cookie -> assertThat(cookie)
                .startsWith(SecurityConfiguration.SESSION_COOKIE + "=")
                .contains("HttpOnly").contains("Secure").containsIgnoringCase("SameSite=Strict"));
    }

    // ---------- aktor operacji ----------

    @Test
    void currentActorIsTheLoggedInAdministratorOrSystem() throws Exception {
        String username = newAdmin();
        long id = jdbc.queryForObject("SELECT id FROM core.app_user WHERE username = ?", Long.class, username);
        assertThat(currentActor.userId()).isEmpty();

        var principal = new AdminPrincipal(id, username, null, true);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        assertThat(currentActor.userId()).contains(id);

        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("inny", null, List.of()));
        assertThat(currentActor.userId()).isEmpty();
    }

    // ---------- polecenie zakładania kont (WF-A-02) ----------

    private record Run(int code, String out, String err) {
    }

    private Run command(String[] args, String... passwords) {
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        var answers = new AtomicInteger();
        int code = AccountCommand.run(args, prompt -> answers.get() < passwords.length
                        ? passwords[answers.getAndIncrement()].toCharArray() : null,
                dataSource::getConnection, encoder, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Run(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    @Test
    void createUserCommandCreatesAccountWithAuditEntry() throws Exception {
        String username = "cli-" + SEQUENCE.incrementAndGet();

        Run created = command(new String[] {"create-user", username.toUpperCase()}, PASSWORD, PASSWORD);
        assertThat(created.code()).as(created.err()).isZero();
        assertThat(created.out()).contains("Założono konto " + username);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM core.audit_log a JOIN core.app_user u "
                + "ON a.target_id = u.id::text WHERE u.username = ? AND a.action = 'ADMIN_USER_CREATED' "
                + "AND a.actor_user_id IS NULL", Long.class, username)).isEqualTo(1);
        login(username, PASSWORD, "10.0.7.1").andExpect(redirectedUrl("/"));

        Run duplicate = command(new String[] {"create-user", username}, PASSWORD, PASSWORD);
        assertThat(duplicate.code()).isEqualTo(1);
        assertThat(duplicate.err()).contains("już istnieje");
    }

    @Test
    void setPasswordCommandChangesThePassword() throws Exception {
        String username = newAdmin();
        String changed = "nowe-haslo-po-zmianie";

        assertThat(command(new String[] {"set-password", username}, changed, changed).code()).isZero();
        login(username, PASSWORD, "10.0.8.1").andExpect(redirectedUrl("/login?error"));
        login(username, changed, "10.0.8.2").andExpect(redirectedUrl("/"));

        assertThat(command(new String[] {"set-password", "brak-konta-" + SEQUENCE.incrementAndGet()}, changed,
                changed).err()).contains("nie istnieje");
    }

    @Test
    void commandRejectsBadInput() {
        assertThat(command(new String[] {}).code()).isEqualTo(2);
        assertThat(command(new String[] {"drop-user", "x"}).code()).isEqualTo(2);
        assertThat(command(new String[] {"create-user"}).code()).isEqualTo(2);
        assertThat(command(new String[] {"create-user", "krotkie"}, "za-krotkie", "za-krotkie").err())
                .contains("Hasło: od 12");
        assertThat(command(new String[] {"create-user", "x"}, PASSWORD, PASSWORD).err()).contains("Login:");
        assertThat(command(new String[] {"create-user", "rozne-hasla"}, PASSWORD, PASSWORD + "!").err())
                .contains("różnią");
        assertThat(command(new String[] {"create-user", "bez-hasla"}).code()).isEqualTo(1);
    }

    @Test
    void localSeederDoesNothingWhenAccountsExist() throws Exception {
        newAdmin();
        long before = jdbc.queryForObject("SELECT count(*) FROM core.app_user", Long.class);
        new LocalAdminSeeder(dataSource, encoder).run(null);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM core.app_user", Long.class)).isEqualTo(before);
    }
}
