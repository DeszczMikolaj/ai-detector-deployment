package detector.admin.web.ui;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Ustawienia widoków panelu.
 *
 * @param environmentLabel oznaczenie środowiska w nagłówku każdej strony ({@code badge--env}); prototyp ma tylko DEV
 */
@ConfigurationProperties("detector.ui")
public record UiProperties(@DefaultValue("DEV") String environmentLabel) {

    public UiProperties {
        if (environmentLabel == null || environmentLabel.isBlank() || environmentLabel.length() > 12) {
            throw new IllegalArgumentException("detector.ui.environment-label: 1–12 znaków");
        }
    }
}
