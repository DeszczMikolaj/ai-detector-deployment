package detector.admin.application.view;

/** Globalna ważność cechy (średnia |SHAP|) w obu modelach; {@code labelPl} ze słownika cech FE-08. */
public record GlobalImportance(String feature, String labelPl, double meanAbsShapChampion,
                               double meanAbsShapChallenger, int rankChampion, int rankChallenger) {
}
