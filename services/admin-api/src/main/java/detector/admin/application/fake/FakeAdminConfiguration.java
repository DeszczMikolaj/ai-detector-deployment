package detector.admin.application.fake;

import detector.admin.application.port.AuditPort;
import detector.admin.application.port.CatalogPort;
import detector.admin.application.port.ModelPort;
import detector.admin.application.port.OverviewPort;
import detector.admin.application.port.ReleaseLogPort;
import detector.admin.application.port.RunPort;
import detector.admin.application.port.SamplePort;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Atrapy portów admin-ui (profil {@code fake}): dane demonstracyjne w pamięci, bez AWS. Stały zegar jest prywatny
 * dla atrap — konfiguracja nie wystawia globalnego beana {@code Clock}.
 */
@Configuration(proxyBeanMethods = false)
@Profile("fake")
@EnableConfigurationProperties(FakeProperties.class)
public class FakeAdminConfiguration {

    @Bean
    FakeAdminState fakeAdminState(FakeProperties properties) {
        var state = FakeAdminState.demo(properties.runTickEvery());
        state.failingChunk = properties.failingChunk();
        return state;
    }

    @Bean
    SamplePort fakeSamplePort(FakeAdminState state) {
        return new FakeSamplePort(state);
    }

    @Bean
    RunPort fakeRunPort(FakeAdminState state) {
        return new FakeRunPort(state);
    }

    @Bean
    ModelPort fakeModelPort(FakeAdminState state) {
        return new FakeModelPort(state);
    }

    @Bean
    OverviewPort fakeOverviewPort(FakeAdminState state) {
        return new FakeOverviewPort(state);
    }

    @Bean
    CatalogPort fakeCatalogPort(FakeAdminState state) {
        return new FakeCatalogPort(state);
    }

    @Bean
    AuditPort fakeAuditPort(FakeAdminState state) {
        return new FakeAuditPort(state);
    }

    @Bean
    ReleaseLogPort fakeReleaseLog() {
        return new FakeReleaseLog();
    }
}
