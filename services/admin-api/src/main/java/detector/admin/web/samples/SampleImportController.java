package detector.admin.web.samples;

import detector.admin.application.port.SamplePort;
import detector.admin.application.port.Upload;
import detector.admin.application.port.ValidationException;
import detector.admin.application.view.ImportReport;
import detector.admin.web.error.ViewUnavailableException;
import detector.admin.web.ui.LayoutAdvice;
import detector.admin.web.ui.Texts;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.ModelAndView;

/**
 * Import próbek z pliku JSON Lines (WF-A-04): do {@value Upload#MAX_BYTES} bajtów i {@value Upload#MAX_RECORDS}
 * rekordów, jeden obiekt na wiersz ({@code text}, opcjonalnie {@code domain}, {@code license}, {@code sourceRef},
 * {@code note}). Wynik to raport na tej samej stronie: przyjęte rekordy i odrzucone z kodem (duplikat z linkiem,
 * duplikat zbioru testowego, błędny rekord). Plik nie trafia na dysk ani do logów — port czyta strumień.
 */
@Controller
class SampleImportController {

    static final String PATH = "/admin/samples/import";

    private final ObjectProvider<SamplePort> samples;
    private final Texts texts;

    SampleImportController(ObjectProvider<SamplePort> samples, Texts texts) {
        this.samples = samples;
        this.texts = texts;
    }

    @GetMapping(PATH)
    ModelAndView form() {
        ViewUnavailableException.require(samples, SamplePort.class);
        return view(ImportView.EMPTY, false, HttpStatus.OK);
    }

    @PostMapping(PATH)
    ModelAndView importFile(@RequestParam(name = "file", required = false) MultipartFile file,
                            @RequestHeader(name = "HX-Request", required = false) String hx) {
        boolean htmx = "true".equals(hx);
        SamplePort port = ViewUnavailableException.require(samples, SamplePort.class);
        try {
            if (file == null) {
                throw ValidationException.of("file", "REQUIRED");
            }
            var upload = new Upload(file.getOriginalFilename(), file.getContentType(), file.getSize(),
                    file::getInputStream);
            return view(report(port.importFile(upload)), htmx, HttpStatus.OK);
        } catch (ValidationException e) {
            var v = e.violations().getFirst();
            String message = texts.find("samples.import.error." + v.field() + "." + v.code())
                    .orElseGet(() -> texts.get("error.violation", v.field(), v.code()));
            return view(new ImportView(null, message, List.of()), htmx, HttpStatus.UNPROCESSABLE_CONTENT);
        }
    }

    ImportView report(ImportReport report) {
        var rows = report.issues().stream().map(issue -> new ImportView.IssueRow(issue.record(),
                fieldLabel(issue.field()), issue.code(), message(issue.field(), issue.code()),
                issue.existingSampleId() == null ? null : SampleLinks.detail(issue.existingSampleId()),
                "TEST_SET_DUPLICATE".equals(issue.code()))).toList();
        return new ImportView(report, null, rows);
    }

    private String fieldLabel(String field) {
        return field == null ? texts.get("samples.import.field.none")
                : texts.find("samples.import.field." + field).orElse(field);
    }

    /** Komunikat dla pary pole–kod, potem dla samego kodu; nieznany kod zostaje widoczny. */
    private String message(String field, String code) {
        return texts.find("samples.import.issue." + field + "." + code)
                .or(() -> texts.find("samples.import.issue." + code))
                .orElseGet(() -> texts.get("samples.import.issue.unknown", code));
    }

    static ModelAndView view(ImportView view, boolean htmx, HttpStatus status) {
        var mav = new ModelAndView(htmx ? "samples/importSection" : "samples/import");
        mav.addObject("importView", view);
        mav.setStatus(status);
        return mav;
    }

    /**
     * Plik ponad limit multipart odrzuca kontener, zanim żądanie dotrze do kontrolera — ta sama strona importu z
     * komunikatem przy polu i kodem 413 zamiast ogólnej strony błędu.
     */
    @ControllerAdvice
    @Order(Ordered.HIGHEST_PRECEDENCE)
    static class TooLargeAdvice {

        private final Texts texts;
        private final LayoutAdvice layout;

        TooLargeAdvice(Texts texts, LayoutAdvice layout) {
            this.texts = texts;
            this.layout = layout;
        }

        @ExceptionHandler(MaxUploadSizeExceededException.class)
        ModelAndView tooLarge(HttpServletRequest request) {
            boolean htmx = "true".equals(request.getHeader("HX-Request"));
            // Metody @ModelAttribute nie działają dla obsługi wyjątków — układ strony dokładamy sami.
            var mav = view(new ImportView(null, texts.get("samples.import.error.file.TOO_LARGE"), List.of()), htmx,
                    HttpStatus.PAYLOAD_TOO_LARGE);
            mav.addObject("layout", layout.layout(request));
            return mav;
        }
    }
}
