package detector.admin.application.view;

import java.util.Objects;

/** ROC-AUC w przekroju (domena albo generator). */
public record SliceComparison(SliceType type, String value, int n, double championRocAuc, double challengerRocAuc,
                              double delta, boolean passed) {

    public SliceComparison {
        Objects.requireNonNull(type, "type");
    }
}
