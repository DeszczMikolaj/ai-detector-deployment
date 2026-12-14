package detector.admin.application.port;

import detector.admin.application.view.ModelDetail;
import detector.admin.application.view.ModelRow;
import detector.admin.application.view.PromotionStatusView;
import java.util.List;
import java.util.UUID;

/**
 * Rejestr modeli i procedura wydania (A9–A11, ADR-0012, ADR-0023). Operacje zmieniające championa są idempotentne
 * względem klucza: powtórzenie z tym samym kluczem i danymi zwraca ten sam identyfikator procedury.
 */
public interface ModelPort {

    List<ModelRow> list();

    /** @throws NotFoundException brak modelu */
    ModelDetail detail(String version);

    /**
     * Promuje challengera.
     *
     * @param expectedChampion champion widziany w formularzu (optymistyczna blokada)
     * @param confirmVersion   wersja przepisana przez administratora — musi być równa {@code version}
     * @return identyfikator procedury ({@link #promotion(long)})
     * @throws ValidationException {@code confirmVersion:MISMATCH}
     * @throws ConflictException   champion się zmienił ({@link ConflictException#CHAMPION_CHANGED}), model nie jest
     *                             promowalny ({@link ConflictException#INVALID_STATE}) albo klucz użyty z innymi
     *                             danymi ({@link ConflictException#IDEMPOTENCY_KEY_REUSED})
     * @throws NotFoundException   brak modelu
     */
    long promote(String version, String expectedChampion, String confirmVersion, UUID idempotencyKey);

    /**
     * Przywraca zarchiwizowanego byłego championa.
     *
     * @throws ConflictException model nie jest celem przywrócenia ({@link ConflictException#INVALID_STATE})
     * @throws NotFoundException brak modelu
     */
    long rollback(String targetVersion, UUID idempotencyKey);

    /**
     * Odrzuca challengera.
     *
     * @throws ValidationException pusty powód ({@code reason:REQUIRED})
     * @throws ConflictException   model nie jest challengerem ({@link ConflictException#INVALID_STATE})
     * @throws NotFoundException   brak modelu
     */
    void reject(String version, String reason, UUID idempotencyKey);

    /**
     * Stan procedury wydania (polling co 2 s). Kroków pośrednich nie ma — tylko {@code RUNNING}, {@code DONE},
     * {@code FAILED} (review PR #61, 05.12).
     *
     * @throws NotFoundException brak procedury
     */
    PromotionStatusView promotion(long id);
}
