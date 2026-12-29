package detector.admin.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;

/**
 * Test widoku jako zalogowany administrator (M08): każde żądanie MockMvc ma rolę ADMIN i poprawny token CSRF w
 * nagłówku, tak jak przeglądarka po zalogowaniu. Odrzucanie żądań bez sesji lub tokenu sprawdza
 * {@code SecurityIntegrationTest}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@WithMockUser(username = "admin", roles = "ADMIN")
@Import(SignedInAdmin.CsrfByDefault.class)
public @interface SignedInAdmin {

    /** Tylko przez {@code @Import}: {@code @TestConfiguration} nie podlega skanowaniu, więc nie zmienia innych testów. */
    @TestConfiguration(proxyBeanMethods = false)
    class CsrfByDefault {

        @Bean
        MockMvcBuilderCustomizer csrfTokenInEveryRequest() {
            return builder -> builder.defaultRequest(get("/").with(csrf().asHeader()));
        }
    }
}
