package detector.admin.web.samples;

import detector.admin.application.port.BulkAction;
import detector.admin.application.port.NewSample;
import detector.admin.application.port.Pageable;
import detector.admin.application.port.RejectDecision;
import detector.admin.application.port.SampleFilter;
import detector.admin.application.port.SamplePort;
import detector.admin.application.port.ValidationException;
import detector.admin.application.port.ValidationException.Violation;
import detector.admin.application.view.BulkResult;
import detector.admin.application.view.RejectionReason;
import detector.admin.application.view.SampleStatus;
import detector.admin.application.view.SampleType;
import detector.admin.web.error.ViewUnavailableException;
import detector.admin.web.htmx.Redirects;
import detector.admin.web.ui.QueryString;
import detector.admin.web.ui.Texts;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

/**
 * Próbki (A4, WF-A-03…06): kolejka z filtrami w URL, szczegóły w szufladzie (htmx) albo na stronie, dodanie,
 * decyzje i akcje zbiorcze. Tekst próbki jest tylko w szczegółach i w formularzu po błędzie — nigdy w URL, logach ani
 * komunikatach (ADR-0006, zasada 4). Liczba tokenów przed etapem VALIDATE jest podpisana jako szacunek.
 */
@Controller
class SamplesController {

    static final String LIST = "/admin/samples";
    private static final String HX = "HX-Request";
    private static final String RESTORE = "HX-History-Restore-Request";
    private static final Pattern DOMAIN = Pattern.compile("[a-z][a-z0-9_]{0,49}");
    private static final Set<String> DONE = Set.of("added", "approved", "rejected");

    private final ObjectProvider<SamplePort> samples;
    private final Texts texts;

    SamplesController(ObjectProvider<SamplePort> samples, Texts texts) {
        this.samples = samples;
        this.texts = texts;
    }

    // ---------- kolejka ----------

    @GetMapping(LIST)
    ModelAndView list(@RequestParam(required = false) String status, @RequestParam(required = false) String type,
                      @RequestParam(required = false) String domain, @RequestParam(required = false) String sort,
                      @RequestParam(defaultValue = "0") String page,
                      @RequestHeader(name = HX, required = false) String hx,
                      @RequestHeader(name = RESTORE, required = false) String restore, HttpServletResponse response) {
        SamplesView view = query(status, type, domain, sort, page);
        response.setHeader(HttpHeaders.VARY, HX);
        return listView(view, fragment(hx, restore), view.page() == null ? HttpStatus.UNPROCESSABLE_CONTENT
                : HttpStatus.OK);
    }

    @PostMapping(LIST + "/bulk")
    ModelAndView bulk(@RequestParam(name = "ids", required = false) List<String> ids,
                      @RequestParam(required = false) String action, @RequestParam(required = false) String reason,
                      @RequestParam(required = false) String comment,
                      @RequestParam(required = false) String status, @RequestParam(required = false) String type,
                      @RequestParam(required = false) String domain, @RequestParam(required = false) String sort,
                      @RequestParam(defaultValue = "0") String page,
                      @RequestHeader(name = HX, required = false) String hx, HttpServletResponse response) {
        HttpStatus code = HttpStatus.OK;
        String message;
        BulkResult result = null;
        BulkForm form = BulkForm.EMPTY;
        try {
            List<Long> parsed = ids(ids);
            BulkAction bulkAction = switch (action == null ? "" : action) {
                case "approve" -> BulkAction.approve();
                case "reject" -> BulkAction.reject(new RejectDecision(reason(reason), comment));
                default -> throw ValidationException.of("action", "REQUIRED");
            };
            result = port().bulk(bulkAction, parsed);
            message = texts.get("samples.bulk.done." + action, result.succeeded().size(), result.failed().size());
        } catch (ValidationException e) {
            code = HttpStatus.UNPROCESSABLE_CONTENT;
            Map<String, String> errors = new LinkedHashMap<>();
            e.violations().forEach(v -> errors.putIfAbsent(v.field(), message("bulk", v)));
            message = String.join(" ", errors.values());
            form = new BulkForm(ids, action, reason, comment, errors);
        }
        // Po akcji kolejka z tym samym filtrem — stan próbek się zmienił, więc lista jest czytana od nowa.
        SamplesView view = query(status, type, domain, sort, page).withBulk(result, message, form);
        response.setHeader(HttpHeaders.VARY, HX);
        return listView(view, "true".equals(hx), code);
    }

    private SamplesView query(String status, String type, String domain, String sort, String page) {
        Map<String, String> errors = new LinkedHashMap<>();
        SampleStatus statusValue = parse(SampleStatus.class, status, "status", errors);
        SampleType typeValue = parse(SampleType.class, type, "type", errors);
        String domainValue = domain == null || domain.isBlank() ? null : domain.strip();
        if (domainValue != null && !DOMAIN.matcher(domainValue).matches()) {
            errors.put("domain", texts.get("samples.error.domain.INVALID"));
            domainValue = null;
        }
        String sortKey = sort == null || sort.isBlank() ? "newest" : sort;
        if (!SamplesView.SORTS.containsKey(sortKey)) {
            errors.put("sort", texts.get("samples.error.sort.INVALID"));
        }
        int pageNumber = pageNumber(page, errors);
        if (!errors.isEmpty()) {
            return new SamplesView(status, type, domain, sort, errors, null, null, null, null, null,
                    BulkForm.EMPTY);
        }
        var filter = new SampleFilter(statusValue, typeValue, domainValue);
        String portSort = SamplesView.SORTS.get(sortKey);
        var result = port().page(filter, new Pageable(pageNumber, Pageable.DEFAULT_SIZE, portSort));
        if (result.items().isEmpty() && result.totalPages() > 0 && pageNumber >= result.totalPages()) {
            // Decyzja zdjęła z filtra ostatnią próbkę tej strony: pokaż ostatnią istniejącą.
            result = port().page(filter, new Pageable(result.totalPages() - 1, Pageable.DEFAULT_SIZE, portSort));
        }
        return new SamplesView(status, type, domain, sort, Map.of(), result,
                result.hasPrevious() ? href(status, type, domain, sort, result.page() - 1) : null,
                result.hasNext() ? href(status, type, domain, sort, result.page() + 1) : null, null, null,
                BulkForm.EMPTY);
    }

    static String href(String status, String type, String domain, String sort, int page) {
        return QueryString.of(LIST).add("status", status).add("type", type).add("domain", domain)
                .add("sort", "newest".equals(sort) ? null : sort).page(page).toString();
    }

    private ModelAndView listView(SamplesView view, boolean fragment, HttpStatus status) {
        var mav = new ModelAndView(fragment ? "samples/section" : "samples/list", Map.of("samples", view));
        mav.setStatus(status);
        return mav;
    }

    // ---------- szczegóły i decyzje ----------

    @GetMapping(LIST + "/{id}")
    ModelAndView detail(@PathVariable long id, @RequestParam(required = false) String done,
                        @RequestHeader(name = HX, required = false) String hx,
                        @RequestHeader(name = RESTORE, required = false) String restore, HttpServletResponse response) {
        response.setHeader(HttpHeaders.VARY, HX);
        String message = done != null && DONE.contains(done) ? done : null;
        return detailView(id, SampleForm.EMPTY, message, fragment(hx, restore), HttpStatus.OK);
    }

    @PostMapping(LIST + "/{id}/approve")
    ModelAndView approve(@PathVariable long id, @RequestHeader(name = HX, required = false) String hx,
                         HttpServletResponse response) {
        port().approve(id);
        return decided(id, "approved", "true".equals(hx), response);
    }

    @PostMapping(LIST + "/{id}/reject")
    ModelAndView reject(@PathVariable long id, @RequestParam(required = false) String reason,
                        @RequestParam(required = false) String comment,
                        @RequestHeader(name = HX, required = false) String hx, HttpServletResponse response) {
        boolean htmx = "true".equals(hx);
        try {
            port().reject(id, new RejectDecision(reason(reason), comment));
        } catch (ValidationException e) {
            Map<String, String> values = new HashMap<>();
            values.put("reason", reason == null ? "" : reason);
            values.put("comment", comment == null ? "" : comment);
            return detailView(id, new SampleForm(values, errors("reject", e), null, null), null, htmx,
                    HttpStatus.UNPROCESSABLE_CONTENT);
        }
        return decided(id, "rejected", htmx, response);
    }

    /** Po decyzji: htmx — odświeżona szuflada i zdarzenie dla kolejki; bez htmx — Post/Redirect/Get. */
    private ModelAndView decided(long id, String done, boolean htmx, HttpServletResponse response) {
        if (!htmx) {
            return Redirects.seeOther(SampleLinks.detail(id) + "?done=" + done, false, response);
        }
        response.setHeader("HX-Trigger", "samples-changed");
        return detailView(id, SampleForm.EMPTY, done, true, HttpStatus.OK);
    }

    private ModelAndView detailView(long id, SampleForm form, String done, boolean fragment, HttpStatus status) {
        Map<String, Object> model = new HashMap<>();
        model.put("detail", port().detail(id));
        model.put("form", form);
        model.put("reasons", List.of(RejectionReason.values()));
        if (done != null) {
            model.put("done", done);
        }
        var mav = new ModelAndView(fragment ? "samples/drawer" : "samples/detail", model);
        mav.setStatus(status);
        return mav;
    }

    // ---------- dodanie ----------

    @GetMapping(LIST + "/new")
    String newSample(Model model) {
        model.addAttribute("form", SampleForm.EMPTY);
        return "samples/new";
    }

    @PostMapping(LIST)
    ModelAndView add(@RequestParam(required = false) String text, @RequestParam(required = false) String domain,
                     @RequestParam(required = false) String license, @RequestParam(required = false) String sourceRef,
                     @RequestParam(required = false) String note,
                     @RequestHeader(name = HX, required = false) String hx, HttpServletResponse response) {
        boolean htmx = "true".equals(hx);
        try {
            long id = port().add(new NewSample(text, domain, license, sourceRef, note));
            return Redirects.seeOther(SampleLinks.detail(id) + "?done=added", htmx, response);
        } catch (ValidationException e) {
            Map<String, String> values = new HashMap<>();
            values.put("text", text == null ? "" : text);
            values.put("domain", domain == null ? "" : domain);
            values.put("license", license == null ? "" : license);
            values.put("sourceRef", sourceRef == null ? "" : sourceRef);
            values.put("note", note == null ? "" : note);
            String duplicate = e.violations().stream().filter(v -> "DUPLICATE".equals(v.code()))
                    .map(v -> SampleLinks.fromPortHref(v.href())).filter(Objects::nonNull).findFirst()
                    .orElse(null);
            var form = new SampleForm(values, errors("add", e), duplicate, null);
            var mav = new ModelAndView(htmx ? "samples/form" : "samples/new", Map.of("form", form));
            mav.setStatus(HttpStatus.UNPROCESSABLE_CONTENT);
            return mav;
        }
    }

    // ---------- wspólne ----------

    private Map<String, String> errors(String context, ValidationException e) {
        Map<String, String> errors = new LinkedHashMap<>();
        e.violations().forEach(v -> errors.putIfAbsent(v.field(), message(context, v)));
        return errors;
    }

    private String message(String context, Violation v) {
        return texts.find("samples." + context + ".error." + v.field() + "." + v.code())
                .or(() -> texts.find("samples.error." + v.field() + "." + v.code()))
                .orElseGet(() -> texts.get("error.violation", v.field(), v.code()));
    }

    private static boolean fragment(String hx, String restore) {
        return "true".equals(hx) && !"true".equals(restore);
    }

    private <E extends Enum<E>> E parse(Class<E> type, String value, String field, Map<String, String> errors) {
        if (value == null || value.isBlank()) {
            return null;
        }
        for (E constant : type.getEnumConstants()) {
            if (constant.name().equals(value)) {
                return constant;
            }
        }
        errors.put(field, texts.get("samples.error." + field + ".INVALID"));
        return null;
    }

    private int pageNumber(String value, Map<String, String> errors) {
        try {
            int page = Integer.parseInt(value.strip());
            if (page >= 0) {
                return page;
            }
        } catch (NumberFormatException e) {
            // niżej: ten sam komunikat co dla liczby ujemnej
        }
        errors.put("page", texts.get("audit.error.page.OUT_OF_RANGE"));
        return 0;
    }

    private static RejectionReason reason(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return RejectionReason.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw ValidationException.of("reason", "INVALID");
        }
    }

    private static List<Long> ids(List<String> raw) {
        List<Long> ids = new ArrayList<>();
        for (String value : raw == null ? List.<String>of() : raw) {
            try {
                ids.add(Long.parseLong(value.strip()));
            } catch (NumberFormatException e) {
                throw ValidationException.of("ids", "INVALID");
            }
        }
        if (ids.isEmpty()) {
            throw ValidationException.of("ids", "REQUIRED");
        }
        return ids;
    }

    private SamplePort port() {
        return ViewUnavailableException.require(samples, SamplePort.class);
    }
}
