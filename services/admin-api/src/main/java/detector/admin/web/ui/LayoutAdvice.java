package detector.admin.web.ui;

import detector.admin.web.http.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Dokłada {@link LayoutContext} ({@code layout}) do modelu każdego kontrolera stron panelu. */
@ControllerAdvice
@EnableConfigurationProperties(UiProperties.class)
public class LayoutAdvice {

    private final Texts texts;
    private final UiProperties properties;

    public LayoutAdvice(Texts texts, UiProperties properties) {
        this.texts = texts;
        this.properties = properties;
    }

    @ModelAttribute("layout")
    public LayoutContext layout(HttpServletRequest request) {
        return new LayoutContext(texts, properties.environmentLabel(), CsrfMeta.from(request),
                Navigation.forPath(request.getRequestURI(), texts), RequestIdFilter.of(request));
    }
}
