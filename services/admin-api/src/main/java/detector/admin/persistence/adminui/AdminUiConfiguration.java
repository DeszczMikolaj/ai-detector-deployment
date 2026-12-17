package detector.admin.persistence.adminui;

import detector.admin.application.sample.AdmissionChecks;
import detector.admin.application.sample.LanguageDetector;
import detector.admin.application.sample.TokenEstimator;
import detector.admin.language.LinguaLanguageDetector;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Beany realizacji portów admin-ui na bazie (R03). {@link LanguageDetector} jest warunkowy, żeby testy mogły podstawić
 * atrapę. Aktora operacji ({@code CurrentActor}) dostarcza Spring Security (M08, {@code detector.admin.security}).
 */
@Configuration(proxyBeanMethods = false)
class AdminUiConfiguration {

    @Bean
    @ConditionalOnMissingBean
    LanguageDetector languageDetector() {
        return new LinguaLanguageDetector();
    }

    @Bean
    TokenEstimator tokenEstimator() {
        return new TokenEstimator();
    }

    @Bean
    AdmissionChecks admissionChecks(LanguageDetector languageDetector, TokenEstimator tokenEstimator) {
        return new AdmissionChecks(languageDetector, tokenEstimator);
    }

    @Bean
    @ConditionalOnMissingBean
    Clock clock() {
        return Clock.systemUTC();
    }
}
