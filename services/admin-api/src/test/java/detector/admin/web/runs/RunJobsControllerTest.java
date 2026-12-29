package detector.admin.web.runs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import detector.admin.application.port.JobFilter;
import detector.admin.application.port.RunPort;
import detector.admin.application.view.BatchJobRow;
import detector.admin.application.view.BatchState;
import detector.admin.application.view.JobKind;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.RunStatusView;
import detector.admin.web.PanelWebTest;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Lista zadań z portu zastępczego, przy domyślnie wyłączonym ponowieniu porcji (S14). */
@WebMvcTest(RunJobsController.class)
@PanelWebTest
class RunJobsControllerTest {

    private static final OffsetDateTime T0 = OffsetDateTime.parse("2026-12-14T08:00:00Z");

    @Autowired
    MockMvc mvc;

    @MockitoBean
    RunPort runs;

    private void run(BatchJobRow... jobs) {
        when(runs.status(7, 0)).thenReturn(Optional.of(new RunStatusView(7, 3, RunStatus.GENERATING, false, List.of(),
                "bielik", "rewrite", "3", "spot", T0, "admin", Optional.empty())));
        when(runs.jobs(any(JobFilter.class))).thenReturn(List.of(jobs));
    }

    private static BatchJobRow job(BatchState state, OffsetDateTime started, OffsetDateTime stopped, String reason,
                                   boolean tooLong) {
        return new BatchJobRow("job-1:0", JobKind.GENERATE, "spot", state, 1, 0, 2, T0, started, stopped, reason,
                tooLong, null);
    }

    private Document page() throws Exception {
        return Jsoup.parse(mvc.perform(get("/admin/runs/7/jobs")).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString());
    }

    @Test
    void jobStuckInRunnableHasAWarningInWords() throws Exception {
        run(job(BatchState.RUNNABLE, null, null, null, true));

        String row = page().select("tr[data-state=RUNNABLE]").text();

        assertThat(row).contains("Generacja", "1 / 2", "czeka na zasoby", "Zbyt długo czeka", "on-demand", "zlecone",
                "Spot");
    }

    @Test
    void failedJobShowsReasonAndDurationButNoRetryWhileTheFlagIsOff() throws Exception {
        run(job(BatchState.FAILED, T0, T0.plusSeconds(125), "Host EC2 <terminated>", false));

        var page = page();

        assertThat(page.select("tr[data-state=FAILED]").text()).contains("2 min 05 s", "Host EC2 <terminated>");
        assertThat(page.select("#retry-chunks, dialog")).isEmpty();
        mvc.perform(get("/admin/runs/7/chunks/retry/confirm")).andExpect(status().isNotFound());
        mvc.perform(post("/admin/runs/7/chunks/retry")).andExpect(status().isNotFound());
        verify(runs, never()).retryFailedChunks(anyLong());
    }

    @Test
    void aChangedJobGivesANewVersionAlthoughTheRunVersionIsTheSame() throws Exception {
        run(job(BatchState.RUNNABLE, null, null, null, false));
        String version = page().select("#run-jobs").attr("hx-get").replaceAll(".*v=", "");
        mvc.perform(get("/admin/runs/7/fragments/jobs").queryParam("v", version).header("HX-Request", "true"))
                .andExpect(status().isNoContent());

        run(job(BatchState.RUNNING, T0, null, null, false));

        mvc.perform(get("/admin/runs/7/fragments/jobs").queryParam("v", version).header("HX-Request", "true"))
                .andExpect(status().isOk());
    }

    @Test
    void runWithoutJobsSaysSo() throws Exception {
        run();

        assertThat(page().select("#run-jobs").text()).contains("nie zleciło jeszcze żadnych zadań");
    }
}
