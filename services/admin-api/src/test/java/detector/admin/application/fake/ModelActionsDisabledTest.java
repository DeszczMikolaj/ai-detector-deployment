package detector.admin.application.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.application.port.ModelPort;
import detector.admin.web.SignedInAdmin;
import java.util.UUID;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** S6: przy {@code admin.models.actions-enabled=false} (domyślnie poza profilem fake) akcji nie ma ani w HTML, ani w API. */
@SpringBootTest(properties = "admin.models.actions-enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles({"fake", "demo"})
@SignedInAdmin
class ModelActionsDisabledTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ModelPort models;

    @Test
    void modelPagesHaveNoActionButtonsOrDialogs() throws Exception {
        for (String version : new String[] {"v1", "v2"}) {
            var page = Jsoup.parse(mvc.perform(get("/admin/models/" + version)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString());
            assertThat(page.select("#actions, dialog, a[data-dialog-open], form[action^=/admin/models]"))
                    .as(version).isEmpty();
            assertThat(page.select("#gates, h1")).as("reszta strony zostaje").isNotEmpty();
        }
        assertThat(models.detail("v1").rollbackTarget()).as("port nadal zgłasza cel przywrócenia").isTrue();
    }

    @Test
    void confirmationPagesAndCommandsAnswer404() throws Exception {
        String key = UUID.randomUUID().toString();
        mvc.perform(get("/admin/models/v2/promote/confirm")).andExpect(status().isNotFound());
        mvc.perform(get("/admin/models/rollback/confirm").queryParam("target", "v1")).andExpect(status().isNotFound());
        mvc.perform(get("/admin/models/v2/reject/confirm")).andExpect(status().isNotFound());
        mvc.perform(post("/admin/models/v2/promote").param("confirmVersion", "v2").param("expectedChampion", "v2")
                .param("idempotencyKey", key)).andExpect(status().isNotFound());
        mvc.perform(post("/admin/models/rollback").param("target", "v1").param("idempotencyKey", key))
                .andExpect(status().isNotFound());
        mvc.perform(post("/admin/models/v2/reject").param("reasonCode", "OTHER").param("reasonText", "x")
                .param("idempotencyKey", key)).andExpect(status().isNotFound());
        assertThat(models.list()).as("nic się nie zmieniło").extracting(r -> r.status().name())
                .containsExactly("CHAMPION", "ARCHIVED");
    }
}
