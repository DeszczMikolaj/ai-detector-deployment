package detector.admin.maintenance;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Retencja logów i zdarzeń — tylko przy {@code detector.maintenance.retention.enabled=true} (EC2). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RetentionProperties.class)
@ConditionalOnProperty(prefix = "detector.maintenance.retention", name = "enabled", havingValue = "true")
@EnableScheduling
public class RetentionConfiguration {

    @Bean
    RetentionMaintenance retentionMaintenance(JdbcTemplate jdbc, PlatformTransactionManager transactions,
                                              RetentionProperties properties) {
        return new RetentionMaintenance(new RetentionStore(jdbc, new TransactionTemplate(transactions)), properties);
    }
}
