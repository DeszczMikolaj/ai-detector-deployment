package detector.admin.web.runs;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.JobQueue;
import detector.admin.application.port.RunPort;
import detector.admin.application.port.StartRun;
import detector.admin.application.port.ValidationException;
import detector.admin.application.view.NewRunForm;
import detector.admin.web.error.ViewUnavailableException;
import detector.admin.web.htmx.Polling;
import detector.admin.web.htmx.Redirects;
import detector.admin.web.ui.Texts;
import io.github.wimdeblauwe.htmx.spring.boot.mvc.HxRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.view.RedirectView;

/**
 * Uruchomienia douczania (A6, P10 cz. 1): formularz {@code /admin/runs/new} z warunkami startu z portu, kolejką
 * spot/on-demand (on-demand wymaga potwierdzenia wyższego kosztu) i kluczem idempotencji; strona
 * {@code /admin/runs/{id}} z etapami odpytywanymi co 3 s z wersją stanu (204 bez zmian, 200, 286 po stanie
 * końcowym) i anulowaniem. Lista zadań Batch i ponowienie porcji:
 * {@link RunJobsController}.
 */
@Controller
class RunsController {

    static final String NEW = "/admin/runs/new";
    static final String RUN = "/admin/runs/{id}";
    static final String FRAGMENT = "/admin/runs/{id}/fragments/status";
    private static final String HX = "HX-Request";

    private final ObjectProvider<RunPort> runs;
    private final Texts texts;

    RunsController(ObjectProvider<RunPort> runs, Texts texts) {
        this.runs = runs;
        this.texts = texts;
    }

    @GetMapping("/admin/runs")
    RedirectView runs() {
        var redirect = new RedirectView(NEW);
        redirect.setStatusCode(HttpStatus.SEE_OTHER);
        redirect.setExposeModelAttributes(false);
        return redirect;
    }

    @GetMapping(NEW)
    ModelAndView newRun() {
        NewRunForm form = port().newRunForm();
        return form(form, RunFormState.fresh(form), false, HttpStatus.OK);
    }

    @PostMapping("/admin/runs")
    ModelAndView start(@RequestParam(required = false) String generatorId,
                       @RequestParam(required = false) String template,
                       @RequestParam(required = false) String queue,
                       @RequestParam(required = false) String confirmOnDemand,
                       @RequestParam(required = false) String idempotencyKey,
                       @RequestHeader(name = HX, required = false) String hx, HttpServletResponse response) {
        boolean htmx = "true".equals(hx);
        RunPort port = port();
        Map<String, String> typed = new HashMap<>();
        typed.put("generatorId", generatorId == null ? "" : generatorId);
        typed.put("template", template == null ? "" : template);
        typed.put("queue", queue == null ? "" : queue);
        typed.put("confirmOnDemand", confirmOnDemand == null ? "" : confirmOnDemand);
        UUID key = parseKey(idempotencyKey);
        NewRunForm form = port.newRunForm();
        if (key == null) {
            return form(form, new RunFormState(form.idempotencyKey(), typed, Map.of(), texts.get("action.keyInvalid")),
                    htmx, HttpStatus.UNPROCESSABLE_CONTENT);
        }
        try {
            StartRun command = command(generatorId, template, queue, confirmOnDemand);
            long id = port.start(command, key);
            return Redirects.seeOther("/admin/runs/" + id, htmx, response);
        } catch (ValidationException e) {
            Map<String, String> errors = new LinkedHashMap<>();
            e.violations().forEach(v -> errors.putIfAbsent(v.field(), message(v.field(), v.code())));
            return form(form, new RunFormState(key.toString(), typed, errors, null), htmx,
                    HttpStatus.UNPROCESSABLE_CONTENT);
        } catch (ConflictException e) {
            String text = texts.get("error.409." + e.code() + ".title") + " " + texts.get("error.409." + e.code());
            return form(form, new RunFormState(key.toString(), typed, Map.of(), text), htmx, HttpStatus.CONFLICT);
        }
    }

    @GetMapping(RUN)
    String run(@PathVariable long id, Model model) {
        model.addAttribute("run", port().status(id, 0).orElseThrow());
        model.addAttribute("cancel", RunCommandForm.cancel(id));
        return "runs/run";
    }

    @HxRequest
    @GetMapping(FRAGMENT)
    ModelAndView status(@PathVariable long id, @RequestParam(name = "v", defaultValue = "0") long sinceVersion,
                        HttpServletResponse response) {
        return port().status(id, sinceVersion)
                .map(view -> Polling.fragment(response, "runs/status", Map.of("run", view), view.terminal()))
                .orElseGet(() -> Polling.noChange(response));
    }

    @GetMapping(FRAGMENT)
    RedirectView statusWithoutHtmx(@PathVariable long id) {
        var redirect = new RedirectView("/admin/runs/" + id);
        redirect.setStatusCode(HttpStatus.SEE_OTHER);
        redirect.setExposeModelAttributes(false);
        return redirect;
    }

    /** Potwierdzenie anulowania bez JavaScriptu; z JavaScriptem ten sam formularz jest w oknie dialogowym. */
    @GetMapping("/admin/runs/{id}/cancel/confirm")
    ModelAndView confirmCancel(@PathVariable long id) {
        port().status(id, 0);
        return new ModelAndView("runs/confirm", Map.of("form", RunCommandForm.cancel(id)));
    }

    /** Anulowanie; uruchomienie po stanie końcowym → 409 z komunikatem w formularzu. */
    @PostMapping("/admin/runs/{id}/cancel")
    ModelAndView cancel(@PathVariable long id, @RequestHeader(name = HX, required = false) String hx,
                        HttpServletResponse response) {
        boolean htmx = "true".equals(hx);
        try {
            port().cancel(id);
        } catch (ConflictException e) {
            return RunJobsController.conflict(RunCommandForm.cancel(id).withError(texts.get("runs.cancel.conflict")),
                    htmx);
        }
        return Redirects.seeOther("/admin/runs/" + id, htmx, response);
    }

    /**
     * Polecenie startu z pól formularza. Szablon jedzie jako {@code id:wersja} (jedno pole wyboru). Kolejka
     * on-demand jest droższa (ADR-0010) — bez zaznaczonego potwierdzenia formularz wraca z błędem przy polu.
     */
    static StartRun command(String generatorId, String template, String queue, String confirmOnDemand) {
        long generator;
        try {
            generator = Long.parseLong(generatorId == null ? "" : generatorId.strip());
        } catch (NumberFormatException e) {
            throw ValidationException.of("generatorId", "REQUIRED");
        }
        String[] parts = template == null ? new String[0] : template.split(":", 2);
        if (parts.length != 2 || parts[0].isBlank()) {
            throw ValidationException.of("template", "REQUIRED");
        }
        int version;
        try {
            version = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            throw ValidationException.of("template", "REQUIRED");
        }
        JobQueue jobQueue;
        try {
            jobQueue = JobQueue.valueOf(queue == null ? "" : queue.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ValidationException.of("queue", "REQUIRED");
        }
        if (jobQueue == JobQueue.ONDEMAND && !"true".equals(confirmOnDemand)) {
            throw ValidationException.of("confirmOnDemand", "REQUIRED");
        }
        return new StartRun(generator, parts[0], version, jobQueue);
    }

    private String message(String field, String code) {
        String key = "templateId".equals(field) || "templateVersion".equals(field) ? "template" : field;
        return texts.find("runs.error." + key + "." + code)
                .orElseGet(() -> texts.get("error.violation", field, code));
    }

    private ModelAndView form(NewRunForm form, RunFormState state, boolean htmx, HttpStatus status) {
        var mav = new ModelAndView(htmx ? "runs/form" : "runs/new", Map.of("form", form, "state", state));
        mav.setStatus(status);
        return mav;
    }

    private static UUID parseKey(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            UUID key = UUID.fromString(raw.strip());
            return key.toString().equals(raw.strip().toLowerCase(Locale.ROOT)) ? key : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private RunPort port() {
        return ViewUnavailableException.require(runs, RunPort.class);
    }
}
