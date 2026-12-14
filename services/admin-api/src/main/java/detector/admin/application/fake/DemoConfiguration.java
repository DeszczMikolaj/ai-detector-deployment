package detector.admin.application.fake;

import detector.admin.application.port.ChampionStatePort;
import detector.admin.application.port.ChampionStatePort.RecordedChampion;
import java.util.Arrays;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

/**
 * Profil {@code demo} (D5): panel na atrapach bez bazy danych. {@code application-demo.yaml} wyłącza autokonfiguracje
 * DataSource, JPA, Spring Data i Flyway; ta konfiguracja usuwa beany z {@code detector.admin.persistence} (adaptery na
 * repozytoriach R02, np. {@code ChampionStateAdapter}) i podaje championa z atrap. Profil {@code fake} bez {@code demo}
 * zostaje bez zmian (baza z Testcontainers).
 */
@Configuration(proxyBeanMethods = false)
@Profile("demo")
class DemoConfiguration {

    static final String PERSISTENCE_PACKAGE = "detector.admin.persistence.";

    /** Usuwa definicje beanów z pakietu persistence, zanim kontekst spróbuje wstrzyknąć im repozytoria JPA. */
    @Bean
    static BeanDefinitionRegistryPostProcessor demoWithoutPersistence() {
        return DemoConfiguration::removePersistenceBeans;
    }

    static void removePersistenceBeans(BeanDefinitionRegistry registry) {
        Arrays.stream(registry.getBeanDefinitionNames())
                .filter(name -> {
                    String className = registry.getBeanDefinition(name).getBeanClassName();
                    return className != null && className.startsWith(PERSISTENCE_PACKAGE);
                })
                .forEach(registry::removeBeanDefinition);
    }

    /** Champion z rejestru atrap (v2, wersja Lambdy 14) zamiast rejestru w PostgreSQL. */
    @Bean
    @Primary
    @Profile("fake")
    ChampionStatePort demoChampionState(FakeAdminState state) {
        return () -> {
            synchronized (state) {
                return state.champion().map(m -> new RecordedChampion(String.valueOf(m.lambdaVersion),
                        "s3://example-demo-artifacts/models/v" + m.version + "/"));
            }
        };
    }

    /**
     * {@code demo} bez {@code fake} nie ma portów admin-ui ani bazy. Sprawdzenie w post-procesorze fabryki beanów
     * działa przed utworzeniem jakiegokolwiek singletona, więc start kończy się tym komunikatem, a nie brakiem beana.
     */
    @Bean
    static BeanFactoryPostProcessor demoRequiresFake(Environment environment) {
        return beanFactory -> requireFake(environment);
    }

    static void requireFake(Environment environment) {
        if (!environment.matchesProfiles("fake")) {
            throw new IllegalStateException(
                    "Profil demo działa tylko z profilem fake: -Dspring-boot.run.profiles=fake,demo");
        }
    }
}
