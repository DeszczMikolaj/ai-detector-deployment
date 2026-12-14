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

        DemoConfiguration.removePersistenceBeans(registry);

        assertThat(registry.getBeanDefinitionNames()).containsExactlyInAnyOrder("other", "factoryBean");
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
