package detector.admin.application.view;

/** Rodzaj wydania usługi oceny uruchamianego z panelu (#57); promocja i rollback modelu to {@link PromotionKind}. */
public enum ReleaseKind {
    /** Nowy obraz z ECR + model championa. */
    CODE,
    /** Obraz i model championa z bieżącą konfiguracją {@code $LATEST}. */
    CONFIG
}
