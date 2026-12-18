package detector.admin.web.release;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.ValidationException;
import detector.admin.application.release.InferenceReleaseService;
import detector.admin.application.view.InferenceReleaseRow;
import detector.admin.application.view.ReleaseKind;
import detector.admin.application.view.ReleaseStatus;
import detector.admin.security.AdminUserDetailsService;
import detector.admin.security.LoginAttempts;
import detector.admin.security.SecurityConfiguration;
import detector.admin.web.ui.Texts;
import gg.jte.springframework.boot.autoconfigure.JteAutoConfiguration;
import gg.jte.springframework.boot.autoconfigure.ServletJteAutoConfiguration;
import java.time.Instant;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(controllers = ReleasesController.class)
@Import({Texts.class, SecurityConfiguration.class})
@WithMockUser(roles = "ADMIN")
@ImportAutoConfiguration({JteAutoConfiguration.class, ServletJteAutoConfiguration.class,
        MessageSourceAutoConfiguration.class})
class ReleasesControllerTest {

    private static final Instant AT = Instant.parse("2026-12-18T09:15:00Z");

    @Autowired MockMvc mvc;

    @MockitoBean InferenceReleaseService releases;
    @MockitoBean AdminUserDetailsService users;
    @MockitoBean LoginAttempts attempts;

    private static Document html(ResultActions result) throws Exception {
        return Jsoup.parse(result.andReturn().getResponse().getContentAsString());
    }

    @Test
    void pageShowsFormsHistoryAndNavigation() throws Exception {
        when(releases.recent()).thenReturn(List.of(
                new InferenceReleaseRow(2, ReleaseKind.CODE, "def5678", ReleaseStatus.SUCCEEDED, "8", "9", null,
                        "mikolaj", AT, AT.plusSeconds(90)),
                new InferenceReleaseRow(1, ReleaseKind.CONFIG, null, ReleaseStatus.FAILED, null, null,
                        "Test dymny nieudany", "system", AT, AT)));

        Document doc = html(mvc.perform(get("/admin/releases")).andExpect(status().isOk()));

        assertThat(doc.title()).startsWith("Wydania usługi oceny");
        assertThat(doc.select("nav a[aria-current=page]").text()).isEqualTo("Wydania");
        assertThat(doc.select("form[action=/admin/releases/code] input[name=_csrf]")).hasSize(1);
        assertThat(doc.select("form[action=/admin/releases/config] input[name=_csrf]")).hasSize(1);
        assertThat(doc.select("#releases tbody tr")).hasSize(2);
        assertThat(doc.select("#releases tbody tr").first().text())
                .contains("Kod def5678", "Wydane", "8 → 9", "mikolaj", "2026-12-18 10:15:00", "2026-12-18 10:16:30");
        assertThat(doc.select("#releases tbody tr").get(1).text()).contains("Nieudane", "Test dymny nieudany");
        assertThat(doc.select("#releases").attr("hx-get")).isEmpty();
        assertThat(doc.select("[style], script:not([src])")).isEmpty();
    }

    @Test
    void runningReleasePollsTheTable() throws Exception {
        when(releases.recent()).thenReturn(List.of(new InferenceReleaseRow(3, ReleaseKind.CONFIG, null,
                ReleaseStatus.RUNNING, null, null, null, "mikolaj", AT, null)));

        Document doc = html(mvc.perform(get("/admin/releases/fragments/table")).andExpect(status().isOk()));

        assertThat(doc.select("#releases").attr("hx-get")).isEqualTo("/admin/releases/fragments/table");
        assertThat(doc.select("#releases").attr("hx-trigger")).isEqualTo("every 3s");
        assertThat(doc.select("#releases tbody tr").text()).contains("Trwa");
    }

    @Test
    void emptyHistory() throws Exception {
        when(releases.recent()).thenReturn(List.of());

        Document doc = html(mvc.perform(get("/admin/releases")).andExpect(status().isOk()));

        assertThat(doc.select("#releases table")).isEmpty();
        assertThat(doc.select("#releases").text()).contains("Nie było jeszcze wydań");
    }

    @Test
    void startedReleasesRedirectToThePage() throws Exception {
        mvc.perform(post("/admin/releases/code").param("imageTag", "def5678").with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/admin/releases"));
        mvc.perform(post("/admin/releases/config").with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/admin/releases"));

        verify(releases).releaseCode("def5678");
        verify(releases).releaseConfig();
    }

    @Test
    void invalidTagIsShownAtTheField() throws Exception {
        when(releases.releaseCode("main")).thenThrow(
                ValidationException.of(InferenceReleaseService.FIELD_TAG, InferenceReleaseService.INVALID_FORMAT));

        Document doc = html(mvc.perform(post("/admin/releases/code").param("imageTag", "main").with(csrf()))
                .andExpect(status().isUnprocessableContent()));

        assertThat(doc.select("#imageTag").attr("value")).isEqualTo("main");
        assertThat(doc.select("#imageTag").attr("aria-invalid")).isEqualTo("true");
        assertThat(doc.select("#imageTag-error").text()).contains("od 7 do 40 znaków");
    }

    @Test
    void runningReleaseIsAConflict() throws Exception {
        when(releases.releaseConfig()).thenThrow(new ConflictException(ConflictException.INVALID_STATE, "Trwa"));

        Document doc = html(mvc.perform(post("/admin/releases/config").with(csrf()))
                .andExpect(status().isConflict()));

        assertThat(doc.select("[role=alert]").text()).contains("Trwa inne wydanie");
    }

    @Test
    void releaseWithoutCsrfTokenIsRejected() throws Exception {
        mvc.perform(post("/admin/releases/config").with(csrf().useInvalidToken())).andExpect(status().isForbidden());

        verify(releases, never()).releaseConfig();
    }
}
