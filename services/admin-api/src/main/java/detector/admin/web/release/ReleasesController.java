package detector.admin.web.release;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.ValidationException;
import detector.admin.application.release.InferenceReleaseService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

/**
 * Wydania usługi oceny (#57, ADR-0025): kod z obrazu w ECR, który zbudowało CI, i konfiguracja {@code $LATEST}
 * po zmianie w Terraform. Formularze działają bez JS; tabela odświeża się przez htmx, dopóki wydanie trwa.
 */
@Controller
class ReleasesController {

    static final String PAGE = "/admin/releases";
    static final String TABLE = PAGE + "/fragments/table";

    private final InferenceReleaseService releases;

    ReleasesController(InferenceReleaseService releases) {
        this.releases = releases;
    }

    @GetMapping(PAGE)
    ModelAndView page() {
        return page(HttpStatus.OK, "", null, null);
    }

    @GetMapping(TABLE)
    ModelAndView table() {
        return new ModelAndView("releases/table", "rows", rows());
    }

    @PostMapping(PAGE + "/code")
    ModelAndView releaseCode(@RequestParam(name = InferenceReleaseService.FIELD_TAG, defaultValue = "") String imageTag) {
        try {
            releases.releaseCode(imageTag);
        } catch (ValidationException e) {
            return page(HttpStatus.UNPROCESSABLE_CONTENT, imageTag, e.violations().getFirst().code(), null);
        } catch (ConflictException e) {
            return page(HttpStatus.CONFLICT, imageTag, null, e.code());
        }
        return new ModelAndView("redirect:" + PAGE);
    }

    @PostMapping(PAGE + "/config")
    ModelAndView releaseConfig() {
        try {
            releases.releaseConfig();
        } catch (ConflictException e) {
            return page(HttpStatus.CONFLICT, "", null, e.code());
        }
        return new ModelAndView("redirect:" + PAGE);
    }

    private ModelAndView page(HttpStatus status, String imageTag, String tagError, String conflict) {
        var mav = new ModelAndView("releases/page");
        mav.addObject("rows", rows());
        mav.addObject("imageTag", imageTag.length() > 64 ? imageTag.substring(0, 64) : imageTag);
        mav.addObject("tagError", tagError);
        mav.addObject("conflict", conflict);
        mav.setStatus(status);
        return mav;
    }

    private List<ReleaseRowView> rows() {
        return releases.recent().stream().map(ReleaseRowView::of).toList();
    }
}
