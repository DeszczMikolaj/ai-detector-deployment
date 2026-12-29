package detector.admin.web.runs;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.JobFilter;
import detector.admin.application.port.RunPort;
import detector.admin.web.error.ViewUnavailableException;
import detector.admin.web.htmx.Polling;
import detector.admin.web.htmx.Redirects;
import detector.admin.web.ui.Texts;
import io.github.wimdeblauwe.htmx.spring.boot.mvc.HxRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

/**
 * Zadania AWS Batch uruchomienia (P10 cz. 2, WF-P-11) i ponowienie nieudanych porcji (WF-P-08, za flagą
 * {@link RunActionsSettings}). Lista odświeża się co 5 s: 204 bez zmian, 200 z nową treścią, 286 po stanie końcowym
 * uruchomienia. Tu prowadzą alerty przeglądu {@code FAILED_CHUNKS} i {@code RUNNABLE_TOO_LONG}.
 */
@Controller
@EnableConfigurationProperties(RunActionsSettings.class)
class RunJobsController {

    static final String PAGE = "/admin/runs/{id}/jobs";
    static final String FRAGMENT = "/admin/runs/{id}/fragments/jobs";
    static final String RETRY = "/admin/runs/{id}/chunks/retry";
    private static final String HX = "HX-Request";

    private final ObjectProvider<RunPort> runs;
    private final RunActionsSettings settings;
    private final Texts texts;

    RunJobsController(ObjectProvider<RunPort> runs, RunActionsSettings settings, Texts texts) {
        this.runs = runs;
        this.settings = settings;
        this.texts = texts;
    }

    @GetMapping(PAGE)
    ModelAndView page(@PathVariable long id) {
        var mav = new ModelAndView("runs/jobs");
        mav.addObject("view", view(id));
        mav.addObject("retry", settings.chunkRetryEnabled() ? RunCommandForm.retry(id) : null);
        return mav;
    }

    @HxRequest
    @GetMapping(FRAGMENT)
    ModelAndView fragment(@PathVariable long id, @RequestParam(name = "v", defaultValue = "0") long sinceVersion,
                          HttpServletResponse response) {
        JobsView view = view(id);
        if (view.version() == sinceVersion && !view.terminal()) {
            return Polling.noChange(response);
        }
        return Polling.fragment(response, "runs/jobsTable", Map.of("view", view), view.terminal());
    }

    /** Fragment otwarty bez htmx prowadzi do pełnej strony. */
    @GetMapping(FRAGMENT)
    ModelAndView fragmentWithoutHtmx(@PathVariable long id, HttpServletResponse response) {
        return Redirects.seeOther("/admin/runs/" + id + "/jobs", false, response);
    }

    /** Potwierdzenie bez JavaScriptu; z JavaScriptem ten sam formularz jest w oknie dialogowym. */
    @GetMapping(RETRY + "/confirm")
    ModelAndView confirm(@PathVariable long id) {
        settings.requireChunkRetry();
        port().status(id, 0);
        return new ModelAndView("runs/confirm", Map.of("form", RunCommandForm.retry(id)));
    }

    @PostMapping(RETRY)
    ModelAndView retry(@PathVariable long id, @RequestHeader(name = HX, required = false) String hx,
                       HttpServletResponse response) {
        settings.requireChunkRetry();
        boolean htmx = "true".equals(hx);
        try {
            port().retryFailedChunks(id);
        } catch (ConflictException e) {
            return conflict(RunCommandForm.retry(id).withError(texts.get("runs.retry.conflict")), htmx);
        }
        return Redirects.seeOther("/admin/runs/" + id + "/jobs", htmx, response);
    }

    /** Konflikt wraca w formularzu: komunikat w rogu strony byłby pod otwartym oknem dialogowym. */
    static ModelAndView conflict(RunCommandForm form, boolean htmx) {
        var mav = new ModelAndView(htmx ? "runs/commandForm" : "runs/confirm");
        mav.addObject("form", form);
        if (htmx) {
            mav.addObject("inDialog", true);
        }
        mav.setStatus(HttpStatus.CONFLICT);
        return mav;
    }

    private JobsView view(long id) {
        RunPort port = port();
        var run = port.status(id, 0).orElseThrow();
        return JobsView.of(run, port.jobs(JobFilter.ofRun(id)), settings.chunkRetryEnabled());
    }

    private RunPort port() {
        return ViewUnavailableException.require(runs, RunPort.class);
    }
}
