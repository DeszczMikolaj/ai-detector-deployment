package detector.admin.web;

import detector.admin.application.release.InferenceReleaseService;
import detector.admin.security.AdminUserDetailsService;
import detector.admin.security.LoginAttempts;
import detector.admin.security.SecurityConfiguration;
import detector.admin.web.ui.Texts;
import gg.jte.springframework.boot.autoconfigure.JteAutoConfiguration;
import gg.jte.springframework.boot.autoconfigure.ServletJteAutoConfiguration;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Wspólna konfiguracja testów {@code @WebMvcTest} panelu: szablony JTE, teksty i prawdziwy łańcuch M08 bez bazy. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SignedInAdmin
@Import({Texts.class, SecurityConfiguration.class})
@MockitoBean(types = {AdminUserDetailsService.class, LoginAttempts.class, InferenceReleaseService.class})
@ImportAutoConfiguration({JteAutoConfiguration.class, ServletJteAutoConfiguration.class,
        MessageSourceAutoConfiguration.class})
public @interface PanelWebTest {
}
