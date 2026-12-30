package detector.admin.web.models;

import detector.admin.application.port.NotFoundException;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Flaga akcji na modelach (S6): promocja, przywrócenie i odrzucenie. Domyślnie wyłączona — bez usługi promocji (R08)
 * procedura zostałaby w stanie {@code RUNNING} i blokowała kolejne. Przy {@code false} przycisków nie ma, a strony
 * potwierdzenia i polecenia odpowiadają 404. Profil {@code fake} (także {@code demo}) włącza ją w
 * {@code application-fake.yaml}; na EC2 włącza ją PR z R08.
 *
 * @param actionsEnabled {@code admin.models.actions-enabled}
 */
@ConfigurationProperties("admin.models")
public record ModelActionsSettings(@DefaultValue("false") boolean actionsEnabled) {

    /** 404 jak dla nieistniejącego adresu: wyłączona akcja nie zdradza, że istnieje. */
    void requireEnabled() {
        if (!actionsEnabled) {
            throw new NotFoundException("akcja na modelu", "wyłączona");
        }
    }
}
