package detector.admin.application.fake;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.port.AuditPort;
import detector.admin.application.port.CatalogPort;
import detector.admin.application.port.ModelPort;
import detector.admin.application.port.OverviewPort;
import detector.admin.application.port.RunPort;
import detector.admin.application.port.SamplePort;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Profil {@code fake}: wszystkie porty admin-ui to atrapy na wspólnym stanie, tick z konfiguracji, bez globalnego
 * beana {@code Clock}. Baza z Testcontainers (tryb bez bazy wraca w P05).
 */
@SpringBootTest(properties = "detector.fake.run-tick-every=3")
@ActiveProfiles("fake")
@Import(PostgresContainerConfiguration.class)
class FakeProfileContextTest {

    @Autowired
    ApplicationContext context;

    @Test
    void allAdminUiPortsAreFakesSharingOneState() {
        assertThat(context.getBean(SamplePort.class)).isInstanceOf(FakeSamplePort.class);
        assertThat(context.getBean(RunPort.class)).isInstanceOf(FakeRunPort.class);
        assertThat(context.getBean(ModelPort.class)).isInstanceOf(FakeModelPort.class);
        assertThat(context.getBean(OverviewPort.class)).isInstanceOf(FakeOverviewPort.class);
        assertThat(context.getBean(CatalogPort.class)).isInstanceOf(FakeCatalogPort.class);
        assertThat(context.getBean(AuditPort.class)).isInstanceOf(FakeAuditPort.class);
        assertThat(context.getBeansOfType(FakeAdminState.class)).hasSize(1);
    }

    @Test
    void tickComesFromConfigurationAndNoGlobalClockIsExposed() {
        assertThat(context.getBean(FakeAdminState.class).runTickEvery()).isEqualTo(3);
        // Atrapy trzymają zegar w swoim stanie; Clock z innych konfiguracji (np. R03) jest dozwolony.
        var factory = ((ConfigurableApplicationContext) context).getBeanFactory();
        assertThat(context.getBeanNamesForType(Clock.class)).noneMatch(name -> {
            String factoryBean = factory.getBeanDefinition(name).getFactoryBeanName();
            Class<?> declaring = context.getType(factoryBean == null ? name : factoryBean);
            return declaring != null && declaring.getPackageName().equals(FakeAdminState.class.getPackageName());
        });
    }
}
