package detector.admin.application.instance;

import detector.admin.application.port.InstanceControlPort;
import detector.admin.application.port.PipelineActivityPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Wieczorne zatrzymanie instancji — tylko przy {@code detector.maintenance.nightly-stop.enabled=true} (EC2). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(NightlyStopProperties.class)
@ConditionalOnProperty(prefix = "detector.maintenance.nightly-stop", name = "enabled", havingValue = "true")
@EnableScheduling
public class NightlyStopConfiguration {

    @Bean
    NightlyStopService nightlyStopService(PipelineActivityPort activity, InstanceControlPort instance,
                                          NightlyStopProperties properties) {
        return new NightlyStopService(activity, instance, properties);
    }
}
