package detector.admin.web.models;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.ModelPort;
import detector.admin.application.port.NotFoundException;
import detector.admin.application.port.ValidationException;
import detector.admin.application.view.ModelDetail;
import detector.admin.application.view.ModelStatus;
import detector.admin.web.error.ViewUnavailableException;
import detector.admin.web.htmx.Redirects;
import detector.admin.web.ui.Texts;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

/**
 * Akcje na modelach (A3 cz. 2, UC-A10, UC-A11): promocja z przepisaniem wersji, przywrócenie byłego championa i
 * odrzucenie challengera. Formularz jest w {@code <dialog>} na stronie modelu (htmx) albo na stronie potwierdzenia
 * {@code …/confirm} (bez JS). Sukces → Post/Redirect/Get do postępu procedury albo do modelu. Błąd pola → 422 i
 * formularz z komunikatem przy polu; konflikt stanu → 409 i komunikat w formularzu (toast byłby pod modalnym oknem).
 */
@Controller
class ModelActionsController {

    private static final String HX = "HX-Request";

    private final ObjectProvider<ModelPort> models;
    private final Texts texts;
    private final ModelActionsSettings settings;

    ModelActionsController(ObjectProvider<ModelPort> models, Texts texts, ModelActionsSettings settings) {
        this.models = models;
        this.texts = texts;
        this.settings = settings;
    }

    // ---------- strony potwierdzenia (bez JS) ----------

    @GetMapping("/admin/models/{version}/promote/confirm")
    ModelAndView confirmPromote(@PathVariable String version) {
        settings.requireEnabled();
        ModelDetail detail = detail(version);
        if (!detail.promotable()) {
            throw new ConflictException(ConflictException.INVALID_STATE, "Model " + version + " nie jest promowalny");
        }
        return page(ActionForms.promote(version, ActionForms.currentChampion(port())), HttpStatus.OK);
    }

    @GetMapping("/admin/models/rollback/confirm")
    ModelAndView confirmRollback(@RequestParam(required = false) String target) {
        settings.requireEnabled();
        ModelDetail detail = detail(target);
        if (!detail.rollbackTarget()) {
            throw new ConflictException(ConflictException.INVALID_STATE, "Model " + target + " nie jest celem");
        }
        return page(ActionForms.rollback(detail.model()), HttpStatus.OK);
    }

    @GetMapping("/admin/models/{version}/reject/confirm")
    ModelAndView confirmReject(@PathVariable String version) {
        settings.requireEnabled();
        ModelDetail detail = detail(version);
        if (detail.model().status() != ModelStatus.CHALLENGER) {
            throw new ConflictException(ConflictException.INVALID_STATE, "Model " + version + " nie jest challengerem");
        }
        return page(ActionForms.reject(version), HttpStatus.OK);
    }

    // ---------- polecenia ----------

    @PostMapping("/admin/models/{version}/promote")
    ModelAndView promote(@PathVariable String version, @RequestParam(required = false) String expectedChampion,
                         @RequestParam(required = false) String confirmVersion,
                         @RequestParam(required = false) String idempotencyKey,
                         @RequestHeader(name = HX, required = false) String hx, HttpServletResponse response) {
        settings.requireEnabled();
        requireVersion(version);
        String expected = blankToNull(expectedChampion);
        var form = new ActionForm(ActionForm.PROMOTE, version, expected, keyOrNew(idempotencyKey), Map.of(), Map.of(),
                null, null);
        Map<String, String> typed = new HashMap<>();
        typed.put("confirmVersion", confirmVersion == null ? "" : confirmVersion);
        return command(form, typed, idempotencyKey, hx, response,
                key -> "/admin/promotions/" + port().promote(version, expected, confirmVersion, key));
    }

    @PostMapping("/admin/models/rollback")
    ModelAndView rollback(@RequestParam(required = false) String target,
                          @RequestParam(required = false) String idempotencyKey,
                          @RequestHeader(name = HX, required = false) String hx, HttpServletResponse response) {
        settings.requireEnabled();
        requireVersion(target);
        var form = new ActionForm(ActionForm.ROLLBACK, target, null, keyOrNew(idempotencyKey), Map.of(), Map.of(),
                null, port().detail(target).model().championTo());
        return command(form, Map.of(), idempotencyKey, hx, response,
                key -> "/admin/promotions/" + port().rollback(target, key));
    }

    @PostMapping("/admin/models/{version}/reject")
    ModelAndView reject(@PathVariable String version, @RequestParam(required = false) String reasonCode,
                        @RequestParam(required = false) String description,
                        @RequestParam(required = false) String idempotencyKey,
                        @RequestHeader(name = HX, required = false) String hx, HttpServletResponse response) {
        settings.requireEnabled();
        requireVersion(version);
        var form = new ActionForm(ActionForm.REJECT, version, null, keyOrNew(idempotencyKey), Map.of(), Map.of(),
                null, null);
        Map<String, String> typed = new HashMap<>();
        typed.put("reasonCode", reasonCode == null ? "" : reasonCode);
        typed.put("description", description == null ? "" : description);
        return command(form, typed, idempotencyKey, hx, response, key -> {
            port().reject(version, RejectReasons.compose(reasonCode, description, texts), key);
            return "/admin/models/" + version + "?done=rejected";
        });
    }

    // ---------- wspólne ----------

    /**
     * Wykonuje polecenie z kluczem z formularza. Brak albo zły klucz (np. zmieniony ręcznie) → 422 z nowym kluczem,
     * żeby nie zgadywać, czy to powtórzenie.
     */
    private ModelAndView command(ActionForm form, Map<String, String> typed, String rawKey, String hx,
                                 HttpServletResponse response, Function<UUID, String> action) {
        boolean htmx = "true".equals(hx);
        UUID key = parseKey(rawKey);
        if (key == null) {
            return form(form.withErrors(Map.of(), texts.get("action.keyInvalid"), typed), htmx,
                    HttpStatus.UNPROCESSABLE_CONTENT);
        }
        try {
            return Redirects.seeOther(action.apply(key), htmx, response);
        } catch (ValidationException e) {
            Map<String, String> errors = new LinkedHashMap<>();
            e.violations().forEach(v -> errors.putIfAbsent(v.field(), message(form.action(), v.field(), v.code())));
            String general = errors.keySet().stream().anyMatch(typed::containsKey) ? null
                    : String.join(" ", errors.values());
            return form(form.withErrors(errors, general, typed), htmx, HttpStatus.UNPROCESSABLE_CONTENT);
        } catch (ConflictException e) {
            String text = texts.get("error.409." + e.code() + ".title") + " " + texts.get("error.409." + e.code());
            return form(form.withErrors(Map.of(), text, typed), htmx, HttpStatus.CONFLICT);
        }
    }

    private String message(String action, String field, String code) {
        return texts.find("action." + action + ".error." + field + "." + code)
                .or(() -> texts.find("action.error." + field + "." + code))
                .orElseGet(() -> texts.get("error.violation", field, code));
    }

    private ModelAndView form(ActionForm form, boolean htmx, HttpStatus status) {
        if (!htmx) {
            return page(form, status);
        }
        var mav = new ModelAndView("models/form/" + form.action(), Map.of("form", form, "inDialog", true));
        mav.setStatus(status);
        return mav;
    }

    private ModelAndView page(ActionForm form, HttpStatus status) {
        var mav = new ModelAndView("models/confirm", Map.of("form", form));
        mav.setStatus(status);
        return mav;
    }

    private ModelDetail detail(String version) {
        requireVersion(version);
        return port().detail(version);
    }

    private static void requireVersion(String version) {
        if (version == null || !ModelsController.VERSION.matcher(version).matches()) {
            throw new NotFoundException("model", "spoza formatu rejestru");
        }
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

    private static String keyOrNew(String raw) {
        UUID key = parseKey(raw);
        return (key == null ? UUID.randomUUID() : key).toString();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private ModelPort port() {
        return ViewUnavailableException.require(models, ModelPort.class);
    }
}
