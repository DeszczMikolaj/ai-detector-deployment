package detector.admin.application.release;

import detector.admin.application.port.InferenceReleasePort;
import detector.admin.application.port.ReleaseLogPort;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wydania usługi oceny z panelu (#57). Jeden wątek wykonawczy, więc procedury nigdy nie biegną równolegle. Wykonawca
 * nie jest beanem: bean typu {@code Executor} wyłączyłby autokonfigurację {@code applicationTaskExecutor}.
 */
@Configuration(proxyBeanMethods = false)
public class InferenceReleaseConfiguration {

    @Bean(destroyMethod = "shutdown")
    InferenceReleaseService inferenceReleaseService(InferenceReleasePort release, ReleaseLogPort releases) {
        return new InferenceReleaseService(release, releases,
                Executors.newSingleThreadExecutor(Thread.ofPlatform().name("inference-release").factory()));
    }
}
