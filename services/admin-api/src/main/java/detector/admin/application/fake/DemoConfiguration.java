package detector.admin.application.fake;

import detector.admin.application.port.ChampionStatePort;
import detector.admin.application.port.ChampionStatePort.RecordedChampion;
import detector.admin.security.AdminUserDetailsService;
import detector.admin.security.LoginAttempts;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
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
 * repozytoriach R02, np. {@code ChampionStateAdapter}) oraz konta z bazy i podaje championa z atrap. Profil {@code fake} bez {@code demo}
 * zostaje bez zmian (baza z Testcontainers).
 */
@Configuration(proxyBeanMethods = false)
@Profile("demo")
class DemoConfiguration {

    static final String PERSISTENCE_PACKAGE = "detector.admin.persistence.";
    /** Konta i blokada prób z bazy (M08); w profilu demo zastępuje je {@code detector.admin.security.DemoLogin}. */
    static final Set<String> DATABASE_LOGIN_BEANS =
            Set.of(AdminUserDetailsService.class.getName(), LoginAttempts.class.getName());

    /** Usuwa definicje beanów z pakietu persistence, zanim kontekst spróbuje wstrzyknąć im repozytoria JPA. */
    @Bean
    static BeanDefinitionRegistryPostProcessor demoWithoutPersistence() {
        return DemoConfiguration::removePersistenceBeans;
    }

    /**
     * Usuwa beany, których klasa leży w pakiecie persistence, a potem — do skutku — beany tworzone metodami
     * {@code @Bean} usuniętych konfiguracji (ich definicja wskazuje fabrykę, nie klasę), np. {@code currentActor}
     * z {@code AdminUiConfiguration} (R03).
     */
    static void removePersistenceBeans(BeanDefinitionRegistry registry) {
        Set<String> removed = new HashSet<>();
        Arrays.stream(registry.getBeanDefinitionNames())
                .filter(name -> {
                    String className = registry.getBeanDefinition(name).getBeanClassName();
                    return className != null && (className.startsWith(PERSISTENCE_PACKAGE)
                            || DATABASE_LOGIN_BEANS.contains(className));
                })
                .forEach(name -> {
                    registry.removeBeanDefinition(name);
                    removed.add(name);
                });
        boolean changed = !removed.isEmpty();
        while (changed) {
            changed = false;
            for (String name : registry.getBeanDefinitionNames()) {
                String factory = registry.getBeanDefinition(name).getFactoryBeanName();
                if (factory != null && removed.contains(factory)) {
                    registry.removeBeanDefinition(name);
                    removed.add(name);
                    changed = true;
                }
            }
        }
    }

    /** Champion z rejestru atrap (v2, wersja Lambdy 14) zamiast rejestru w PostgreSQL. */
    @Bean
    @Primary
    @Profile("fake")
    ChampionStatePort demoChampionState(FakeAdminState state) {
        return () -> {
            synchronized (state) {
                return state.champion().map(m -> new RecordedChampion(String.valueOf(m.lambdaVersion),
                        "s3://example-demo-artifacts/models/" + m.version + "/"));
            }
        };
    }

    /**
     * Zegar panelu zgodny z czasem atrap (start demo 14.12 + postęp stanu) — inaczej widoki liczące „od startu”
     * (postęp procedury wydania) mieszałyby czas atrap z czasem systemowym. Tylko w {@code demo}; w samym
     * {@code fake} (testy z bazą) atrapy nie wystawiają zegara, a zegar dostarcza R03.
     */
    @Bean
    @Profile("fake")
    Clock demoClock(FakeAdminState state) {
        return new FakeStateClock(state);
    }

    /** Zegar czytający {@link FakeAdminState#now()}; strefa UTC, jak zegary aplikacji. */
    static final class FakeStateClock extends Clock {

        private final FakeAdminState state;

        FakeStateClock(FakeAdminState state) {
            this.state = state;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException("Zegar atrap działa tylko w UTC");
        }

        @Override
        public Instant instant() {
            synchronized (state) {
                return state.now().toInstant();
            }
        }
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
