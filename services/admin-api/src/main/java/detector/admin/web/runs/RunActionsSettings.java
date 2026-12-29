package detector.admin.web.runs;

import detector.admin.application.port.NotFoundException;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Flaga ponowienia porcji (S14, WF-P-08). Domyślnie wyłączona: zlecenie nowego zadania tablicowego należy do części B
 * R05, a do tego czasu adapter rzuca {@link UnsupportedOperationException}. Przy {@code false} przycisku nie ma, a
 * strona potwierdzenia i polecenie odpowiadają 404. Profil {@code fake} (także {@code demo}) włącza ją w
 * {@code application-fake.yaml}; na EC2 włącza ją PR z R05, część B.
 *
 * @param chunkRetryEnabled {@code admin.runs.chunk-retry-enabled}
 */
@ConfigurationProperties("admin.runs")
public record RunActionsSettings(@DefaultValue("false") boolean chunkRetryEnabled) {

    void requireChunkRetry() {
        if (!chunkRetryEnabled) {
            throw new NotFoundException("ponowienie porcji", "wyłączone");
        }
    }
}
