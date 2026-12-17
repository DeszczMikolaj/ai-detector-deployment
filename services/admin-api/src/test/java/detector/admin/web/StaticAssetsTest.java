package detector.admin.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;

/**
 * Zasoby panelu z własnego hosta: htmx w przypiętej wersji (suma SHA-256 jak w README modułu) i budżet JS
 * ≤ 25 KB gzip na panel (megaprompt sekcja 5).
 */
class StaticAssetsTest {

    static final String HTMX = "static/assets/htmx-2.0.11.min.js";
    /** SHA-256 {@code dist/htmx.min.js} z paczki npm htmx.org 2.0.11 (integralność paczki sprawdzona sha512). */
    static final String HTMX_SHA256 = "d6fdc75f204e6bdefa99b69bf1e6d4ac69b8a364f77929f45c13476b4000f717";
    static final String ADMIN_JS = "static/assets/admin.js";
    static final int JS_BUDGET_GZIP_BYTES = 25 * 1024;

    private static byte[] read(String resource) throws IOException {
        try (InputStream in = StaticAssetsTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as(resource).isNotNull();
            return in.readAllBytes();
        }
    }

    private static int gzipSize(byte[] bytes) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var gzip = new GZIPOutputStream(out)) {
            gzip.write(bytes);
        }
        return out.size();
    }

    @Test
    void htmxIsThePinnedReleaseFile() throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(read(HTMX));
        assertThat(HexFormat.of().formatHex(digest)).isEqualTo(HTMX_SHA256);
    }

    @Test
    void javascriptFitsTheBudget() throws Exception {
        int total = gzipSize(read(HTMX)) + gzipSize(read(ADMIN_JS));
        assertThat(total).as("JS panelu administratora, bajty gzip").isLessThanOrEqualTo(JS_BUDGET_GZIP_BYTES);
    }

    @Test
    void adminScriptHasNoEvalOrInlineHtmlInjection() throws Exception {
        String js = new String(read(ADMIN_JS), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(js).doesNotContain("eval(", "new Function", "innerHTML", "localStorage", "sessionStorage",
                "document.write");
    }
}
