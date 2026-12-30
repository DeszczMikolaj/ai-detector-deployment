package detector.admin.web.models;

import detector.admin.application.port.ModelPort;
import detector.admin.application.view.ModelDetail;
import detector.admin.application.view.ModelRow;
import detector.admin.application.view.ModelStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Formularze akcji dostępnych dla modelu. Dostępność pochodzi z portu ({@code promotable}, {@code rollbackTarget},
 * status) — widok jej nie wylicza z bramek.
 */
final class ActionForms {

    private ActionForms() {
    }

    static List<ActionForm> forDetail(ModelDetail detail, ModelPort port) {
        var model = detail.model();
        List<ActionForm> forms = new ArrayList<>();
        if (detail.promotable()) {
            forms.add(promote(model.version(), currentChampion(port)));
        }
        if (detail.rollbackTarget()) {
            forms.add(rollback(model));
        }
        if (model.status() == ModelStatus.CHALLENGER) {
            forms.add(reject(model.version()));
        }
        return forms;
    }

    static ActionForm promote(String version, String expectedChampion) {
        return fresh(ActionForm.PROMOTE, version, expectedChampion);
    }

    static ActionForm rollback(ModelRow target) {
        return new ActionForm(ActionForm.ROLLBACK, target.version(), null, UUID.randomUUID().toString(), Map.of(),
                Map.of(), null, target.championTo());
    }

    static ActionForm reject(String version) {
        return fresh(ActionForm.REJECT, version, null);
    }

    /** Champion widziany teraz — {@code expectedChampion} promocji (port odrzuci promocję, gdy się zmieni). */
    static String currentChampion(ModelPort port) {
        return port.list().stream().filter(m -> m.status() == ModelStatus.CHAMPION).map(ModelRow::version).findFirst()
                .orElse(null);
    }

    private static ActionForm fresh(String action, String version, String expected) {
        return new ActionForm(action, version, expected, UUID.randomUUID().toString(), Map.of(), Map.of(), null, null);
    }
}
