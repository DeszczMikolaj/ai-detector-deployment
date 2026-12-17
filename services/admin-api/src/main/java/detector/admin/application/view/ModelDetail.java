package detector.admin.application.view;

import java.util.Objects;
import java.util.Optional;

/**
 * Szczegóły modelu (A10).
 *
 * @param evaluation     raport champion vs challenger; pusty dla modelu bez ewaluacji (np. pierwszy champion)
 * @param promotable     przycisk „Promuj” aktywny: challenger z raportem, którego bramki blokujące przeszły
 * @param rollbackTarget przycisk „Przywróć” aktywny: zarchiwizowany były champion
 */
public record ModelDetail(ModelRow model, Optional<EvaluationReport> evaluation, boolean promotable,
                          boolean rollbackTarget) {

    public ModelDetail {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(evaluation, "evaluation");
        if (promotable && (model.status() != ModelStatus.CHALLENGER
                || evaluation.map(r -> !r.promotable()).orElse(true))) {
            throw new IllegalArgumentException("promotable wymaga challengera z raportem promotable=true");
        }
        if (rollbackTarget && model.status() != ModelStatus.ARCHIVED) {
            throw new IllegalArgumentException("rollbackTarget wymaga modelu ARCHIVED");
        }
    }
}
