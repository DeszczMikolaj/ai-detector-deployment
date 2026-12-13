package detector.admin.application.view;

/** Krok procedury wydania (ADR-0012, ADR-0023 pkt 4); {@code DONE} i {@code FAILED} są końcowe. */
public enum PromotionStep {
    CREATING_VERSION,
    SMOKE_TEST,
    SWITCHING_ALIAS,
    DONE,
    FAILED;

    /** {@code true} po zakończeniu procedury — sukcesem albo błędem. */
    public boolean terminal() {
        return this == DONE || this == FAILED;
    }
}
