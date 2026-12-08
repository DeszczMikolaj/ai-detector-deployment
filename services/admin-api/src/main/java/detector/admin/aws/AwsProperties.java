package detector.admin.aws;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Konfiguracja integracji z AWS ({@code detector.aws.*}, wartości domyślne dla dev w {@code application.yaml}).
 *
 * @param enabled           {@code false} (domyślnie): zamiast klientów AWS działają adaptery „AWS wyłączone” —
 *                          aplikacja startuje bez poświadczeń; na EC2 {@code true} (M06)
 * @param region            region AWS
 * @param artifactsBucket   bucket artefaktów (modele, zbiory, przebiegi)
 * @param inferenceFunction funkcja Lambda usługi oceny
 * @param inferenceAlias    alias championa
 * @param spotQueue         kolejka Batch na Spot (domyślna, ADR-0010)
 * @param ondemandQueue     kolejka Batch On-Demand (tryb awaryjny)
 * @param apiCallTimeout    limit czasu jednego wywołania API AWS (z ponowieniami)
 * @param invokeTimeout     limit czasu wywołania wersji Lambdy w teście dymnym — pierwszy start nowego obrazu
 *                          z powtórzonym initem trwa do ~35 s
 * @param instanceId        instancja EC2 panelu (z IMDS przez {@code prepare.sh}); {@code null} poza EC2
 */
@ConfigurationProperties("detector.aws")
public record AwsProperties(
        boolean enabled,
        String region,
        String artifactsBucket,
        String inferenceFunction,
        String inferenceAlias,
        String spotQueue,
        String ondemandQueue,
        Duration apiCallTimeout,
        Duration invokeTimeout,
        String instanceId) {
}
