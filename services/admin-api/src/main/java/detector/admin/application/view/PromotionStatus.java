package detector.admin.application.view;

/**
 * Stan procedury wydania ({@code ml.model_promotion.status}, schemat R02). Release-client zwraca wynik albo wyjątek
 * dopiero po całej procedurze (review PR #61, 05.12), więc kroków pośrednich ADR-0023 pkt 4 nie raportujemy.
 */
public enum PromotionStatus {
    RUNNING,
    DONE,
    FAILED;

    /** {@code true} po zakończeniu procedury — sukcesem albo błędem. */
    public boolean terminal() {
        return this != RUNNING;
    }
}
