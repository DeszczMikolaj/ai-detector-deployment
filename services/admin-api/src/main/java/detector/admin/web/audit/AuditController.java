package detector.admin.web.audit;

import detector.admin.application.port.AuditFilter;
import detector.admin.application.port.AuditPort;
import detector.admin.application.port.Pageable;
import detector.admin.application.port.ValidationException;
import detector.admin.web.error.ViewUnavailableException;
import detector.admin.web.ui.Texts;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.UriUtils;

/**
 * Dziennik audytu (WF-A-12, A3 cz. 1): filtr w URL ({@code actor}, {@code action}, {@code from}, {@code to},
 * {@code page}), od najnowszych wpisów, strony po {@value Pageable#DEFAULT_SIZE}. Formularz działa bez JS (GET);
 * z htmx podmienia tylko sekcję {@code #audit} i zapisuje adres w historii. Błędny filtr (data, zakres, strona) → 422
 * z komunikatem przy polu, nie toast. Widok jest 2. na liście cięć (sekcja 7 megapromptu).
 */
@Controller
class AuditController {

    static final String PATH = "/admin/audit";
    static final String SORT = "at,desc";
    private static final int MAX_FILTER_LENGTH = 100;

    private final ObjectProvider<AuditPort> audit;
    private final Texts texts;

    AuditController(ObjectProvider<AuditPort> audit, Texts texts) {
        this.audit = audit;
        this.texts = texts;
    }

    @GetMapping(PATH)
    String audit(@RequestParam(required = false) String actor, @RequestParam(required = false) String action,
                 @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                 @RequestParam(defaultValue = "0") String page,
                 @RequestHeader(name = "HX-Request", required = false) String hxRequest,
                 @RequestHeader(name = "HX-History-Restore-Request", required = false) String historyRestore,
                 HttpServletResponse response, Model model) {
        AuditPort port = ViewUnavailableException.require(audit, AuditPort.class);
        List<ValidationException.Violation> violations = new ArrayList<>();
        String actorValue = limited(actor, "actor", violations);
        String actionValue = limited(action, "action", violations);
        LocalDate fromDate = date(from, "from", violations);
        LocalDate toDate = date(to, "to", violations);
        int pageNumber = pageNumber(page, violations);

        AuditView view;
        if (violations.isEmpty()) {
            try {
                var filter = new AuditFilter(actorValue, actionValue, fromDate, toDate);
                var result = port.audit(filter, new Pageable(pageNumber, Pageable.DEFAULT_SIZE, SORT));
                view = new AuditView(actor, action, from, to, Map.of(), result,
                        result.hasPrevious() ? href(actor, action, from, to, result.page() - 1) : null,
                        result.hasNext() ? href(actor, action, from, to, result.page() + 1) : null);
            } catch (ValidationException e) {
                violations.addAll(e.violations());
                view = null;
            }
        } else {
            view = null;
        }
        if (view == null) {
            response.setStatus(HttpStatus.UNPROCESSABLE_CONTENT.value());
            view = new AuditView(actor, action, from, to, messages(violations), null, null, null);
        }
        response.setHeader(HttpHeaders.VARY, "HX-Request");
        model.addAttribute("audit", view);
        boolean fragment = "true".equals(hxRequest) && !"true".equals(historyRestore);
        return fragment ? "audit/section" : "audit";
    }

    /** Adres strony z tym samym filtrem; parametry kodowane (filtr to dane administratora, nie tekst klienta). */
    static String href(String actor, String action, String from, String to, int page) {
        List<String> params = new ArrayList<>();
        add(params, "actor", actor);
        add(params, "action", action);
        add(params, "from", from);
        add(params, "to", to);
        if (page > 0) {
            params.add("page=" + page);
        }
        return params.isEmpty() ? PATH : PATH + "?" + String.join("&", params);
    }

    /** Wartość kodowana w całości ({@code UriUtils.encode}): także {@code &}, {@code =} i {@code +}. */
    private static void add(List<String> params, String name, String value) {
        if (value != null && !value.isBlank()) {
            params.add(name + "=" + UriUtils.encode(value.strip(), StandardCharsets.UTF_8));
        }
    }

    private static String limited(String value, String field, List<ValidationException.Violation> violations) {
        if (value != null && value.length() > MAX_FILTER_LENGTH) {
            violations.add(new ValidationException.Violation(field, "TOO_LONG", null));
            return null;
        }
        return value;
    }

    private static LocalDate date(String value, String field, List<ValidationException.Violation> violations) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.strip());
        } catch (DateTimeParseException e) {
            violations.add(new ValidationException.Violation(field, "INVALID_DATE", null));
            return null;
        }
    }

    private static int pageNumber(String value, List<ValidationException.Violation> violations) {
        try {
            int page = Integer.parseInt(value.strip());
            if (page >= 0) {
                return page;
            }
        } catch (NumberFormatException e) {
            // niżej: ten sam komunikat co dla liczby ujemnej
        }
        violations.add(new ValidationException.Violation("page", "OUT_OF_RANGE", null));
        return 0;
    }

    private Map<String, String> messages(List<ValidationException.Violation> violations) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (var v : violations) {
            errors.putIfAbsent(v.field(), texts.find("audit.error." + v.field() + "." + v.code())
                    .orElseGet(() -> texts.get("error.violation", v.field(), v.code())));
        }
        return errors;
    }
}
