package detector.admin.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/**
 * Cykl życia sesji przez prawdziwe HTTP (dowód do samooceny ASVS: V3.5.1, V6.2.8, V7.2.3, V7.2.4, V7.4.1): MockMvc nie używa
 * identyfikatorów sesji Tomcata, więc nie pokaże ich wymiany. Profil {@code fake,demo} ma prawdziwy łańcuch
 * bezpieczeństwa i konto z losowym hasłem w logu startu, bez bazy.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"fake", "demo"})
@ExtendWith(OutputCaptureExtension.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
class SessionLifecycleTest {

    private static final Pattern PASSWORD = Pattern.compile("konto admin z hasłem ([\\w-]+)");
    private static final Pattern SESSION = Pattern.compile("JSESSIONID=([^;]+)");

    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    @Value("${local.server.port}")
    int port;

    private HttpResponse<String> send(String method, String path, String session, String form) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, form == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(form));
        if (session != null) {
            request.header("Cookie", "JSESSIONID=" + session);
        }
        if (form != null) {
            request.header("Content-Type", "application/x-www-form-urlencoded");
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String session(HttpResponse<String> response) {
        return response.headers().allValues("Set-Cookie").stream().map(SESSION::matcher).filter(m -> m.find())
                .map(m -> m.group(1)).findFirst().orElse(null);
    }

    private static String csrf(HttpResponse<String> page) {
        return "_csrf=" + encode(Jsoup.parse(page.body()).select("input[name=_csrf]").val());
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String location(HttpResponse<String> response) {
        String value = response.headers().firstValue("Location").orElse("");
        return value.startsWith("http") ? URI.create(value).getPath()
                + (URI.create(value).getQuery() == null ? "" : "?" + URI.create(value).getQuery()) : value;
    }

    private HttpResponse<String> login(String session, String csrf, String password) throws Exception {
        return send("POST", "/login", session, csrf + "&username=admin&password=" + encode(password));
    }

    @Test
    void loginReplacesTheSessionIdAndLogoutEndsItOnTheServer(CapturedOutput output) throws Exception {
        var found = PASSWORD.matcher(output.getAll());
        assertThat(found.find()).as("hasło konta demo w logu").isTrue();
        String password = found.group(1);

        var loginPage = send("GET", "/login", null, null);
        String anonymous = session(loginPage);
        assertThat(anonymous).as("co najmniej 128 bitów szesnastkowo").matches("[0-9A-F]{32,}");

        var changed = login(anonymous, csrf(loginPage), password + " ");
        assertThat(location(changed)).as("hasło porównywane dokładnie, bez obcinania").isEqualTo("/login?error");

        var signedInResponse = login(anonymous, csrf(send("GET", "/login", anonymous, null)), password);
        String signedIn = session(signedInResponse);
        assertThat(signedIn).as("nowy identyfikator po zalogowaniu").isNotNull().isNotEqualTo(anonymous);
        var panel = send("GET", "/admin", signedIn, null);
        assertThat(panel.statusCode()).isEqualTo(200);
        assertThat(send("GET", "/admin", anonymous, null).statusCode()).as("identyfikator sprzed logowania")
                .isEqualTo(302);

        assertThat(send("POST", "/admin/releases/code", signedIn, "imageTag=latest").statusCode())
                .as("polecenie zalogowanego administratora bez tokenu CSRF").isEqualTo(403);
        assertThat(send("GET", "/admin", signedIn, null).statusCode()).as("sesja działa dalej").isEqualTo(200);

        String token = Jsoup.parse(panel.body()).select("meta[name=_csrf]").attr("content");
        assertThat(location(send("POST", "/logout", signedIn, "_csrf=" + encode(token)))).isEqualTo("/login?logout");
        assertThat(send("GET", "/admin", signedIn, null).statusCode()).as("identyfikator po wylogowaniu")
                .isEqualTo(302);
    }
}
