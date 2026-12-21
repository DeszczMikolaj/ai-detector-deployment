package detector.admin.application.model;

import detector.admin.application.view.PromotionKind;

/**
 * Zdarzenie po zapisaniu procedury wydania w stanie {@code RUNNING} (promocja albo przywrócenie). Procedurę wykonuje
 * usługa promocji (R08) przez {@code InferenceReleasePort} i kończy wiersz {@code ml.model_promotion} stanem
 * {@code DONE}/{@code FAILED}. Publikowane w transakcji zapisu — słuchacz (R08) używa
 * {@code @TransactionalEventListener(AFTER_COMMIT)}, żeby widzieć zatwierdzony wiersz i nie startować wydania po
 * wycofanej transakcji.
 *
 * <p>Zdarzenie to tylko przyspieszenie. Źródłem prawdy jest wiersz {@code RUNNING} w {@code ml.model_promotion}
 * (outbox): zdarzenie po commicie może zginąć przy restarcie, więc R08 podejmuje wiersze {@code RUNNING} także przy
 * starcie i okresowo. Inaczej utracona procedura blokowałaby kolejne przez indeks
 * {@code model_promotion_one_running} (review #105, pkt 1).
 *
 * @param promotionId identyfikator {@code ml.model_promotion}
 */
public record PromotionRequested(long promotionId, PromotionKind kind, String fromVersion, String toVersion) {
}
