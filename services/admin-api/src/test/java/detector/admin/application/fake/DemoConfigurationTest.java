package detector.admin.application.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.AdminApiApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** Profil demo: usuwanie beanów persistence i blokada uruchomienia bez profilu fake. */
class DemoConfigurationTest {

    @Test
    void removesOnlyPersistenceBeans() {
        var registry = new DefaultListableBeanFactory();
        var adapter = new RootBeanDefinition();
        adapter.setBeanClassName("detector.admin.persistence.ChampionStateAdapter");
        registry.registerBeanDefinition("championStateAdapter", adapter);
        var other = new RootBeanDefinition();
        other.setBeanClassName("detector.admin.persistenceless.Other");
        registry.registerBeanDefinition("other", other);
        registry.registerBeanDefinition("factoryBean", new RootBeanDefinition());
        for (String loginBean : DemoConfiguration.DATABASE_LOGIN_BEANS) {
            var definition = new RootBeanDefinition();
            definition.setBeanClassName(loginBean);
            registry.registerBeanDefinition(loginBean, definition);
        }

        DemoConfiguration.removePersistenceBeans(registry);

        assertThat(registry.getBeanDefinitionNames()).containsExactlyInAnyOrder("other", "factoryBean");
    }

    @Test
    void removesBeanMethodsOfRemovedPersistenceConfigurations() {
        // R03 (#89): AdminUiConfiguration w persistence.adminui ma metody @Bean (currentActor, clock…) — ich definicje
        // wskazują fabrykę, nie klasę, i bez tej reguły zostałyby osierocone.
        var registry = new DefaultListableBeanFactory();
        var configuration = new RootBeanDefinition();
        configuration.setBeanClassName("detector.admin.persistence.adminui.AdminUiConfiguration");
        registry.registerBeanDefinition("adminUiConfiguration", configuration);
        var currentActor = new RootBeanDefinition();
        currentActor.setFactoryBeanName("adminUiConfiguration");
        currentActor.setFactoryMethodName("currentActor");
        registry.registerBeanDefinition("currentActor", currentActor);
        var nested = new RootBeanDefinition();
        nested.setFactoryBeanName("currentActor");
        nested.setFactoryMethodName("child");
        registry.registerBeanDefinition("nested", nested);
        var webConfiguration = new RootBeanDefinition();
        webConfiguration.setBeanClassName("detector.admin.web.WebConfiguration");
        registry.registerBeanDefinition("webConfiguration", webConfiguration);
        var webBean = new RootBeanDefinition();
        webBean.setFactoryBeanName("webConfiguration");
        webBean.setFactoryMethodName("texts");
        registry.registerBeanDefinition("webBean", webBean);

        DemoConfiguration.removePersistenceBeans(registry);

        assertThat(registry.getBeanDefinitionNames()).containsExactlyInAnyOrder("webConfiguration", "webBean");
    }

    @Test
    void demoClockFollowsFakeTimeInUtc() {
        var state = FakeAdminState.demo(2);
        var clock = new DemoConfiguration.FakeStateClock(state);

        assertThat(clock.getZone()).isEqualTo(java.time.ZoneOffset.UTC);
        assertThat(clock.instant()).isEqualTo(state.now().toInstant());
        state.bump();
        assertThat(clock.instant()).isEqualTo(state.now().toInstant());
        assertThatThrownBy(() -> clock.withZone(java.time.ZoneId.of("Europe/Warsaw")))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void guardAcceptsFakeProfile() {
        var environment = new org.springframework.mock.env.MockEnvironment();
        environment.setActiveProfiles("fake", "demo");
        DemoConfiguration.requireFake(environment);

        environment.setActiveProfiles("demo");
        assertThatThrownBy(() -> DemoConfiguration.requireFake(environment))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void demoWithoutFakeStopsWithClearMessage() {
        var app = new SpringApplicationBuilder(AdminApiApplication.class).profiles("demo")
                .web(WebApplicationType.NONE);

        assertThatThrownBy(app::run).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("fake,demo");
    }
}
