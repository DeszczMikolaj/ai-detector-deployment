package detector.admin.web.overview;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Linki alertów: tylko ścieżki panelu, nic, co przeglądarka potraktowałaby jako inny host albo schemat. */
class AlertRowTest {

    @ParameterizedTest
    @ValueSource(strings = {"/admin", "/admin/models/v2", "/admin/samples?status=PENDING", "/admin/runs/3/jobs#failed",
            "/admin/models/v1.1"})
    void panelPathsStayLinks(String href) {
        assertThat(AlertRow.panelHref(href)).isEqualTo(href);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "/models", "/administrator", "//admin.example.org/admin", "/admin//example.org",
            "/admin/\\example.org", "/admin/ x", "javascript:alert(1)", "https://example.org/admin",
            "admin/models", "/admin/models/\"onmouseover"})
    void everythingElseIsText(String href) {
        assertThat(AlertRow.panelHref(href)).isNull();
    }
}
