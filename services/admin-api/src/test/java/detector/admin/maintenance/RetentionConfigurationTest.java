package detector.admin.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** Retencja powstaje tylko po włączeniu, a wartości z application.yaml wiążą się z rekordem ustawień. */
class RetentionConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(RetentionConfiguration.class)
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
            .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class));

    @Test
    void disabledByDefault() {
        runner.run(context -> assertThat(context).doesNotHaveBean(RetentionMaintenance.class));
    }

    @Test
    void enabledWithSettingsFromApplicationYaml() {
        runner.withPropertyValues("detector.maintenance.retention.enabled=true").run(context -> {
            assertThat(context).hasSingleBean(RetentionMaintenance.class);
            RetentionProperties properties = context.getBean(RetentionProperties.class);
            assertThat(properties.cron()).isEqualTo("0 0 12 * * *");
            assertThat(properties.zone()).isEqualTo("Europe/Warsaw");
            assertThat(properties.logRetentionDays()).isEqualTo(90);
            assertThat(properties.partitionMonthsAhead()).isEqualTo(2);
            assertThat(properties.jobEventRetentionDays()).isEqualTo(30);
        });
    }
}
