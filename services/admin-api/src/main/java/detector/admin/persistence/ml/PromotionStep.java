package detector.admin.persistence.ml;

/** Krok promocji albo rollbacku (tab. 28). */
public enum PromotionStep {
    CREATING_VERSION, SMOKE_TEST, SWITCHING_ALIAS, DONE
}
