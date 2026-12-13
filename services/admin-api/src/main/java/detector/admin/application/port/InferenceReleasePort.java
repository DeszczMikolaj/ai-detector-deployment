package detector.admin.application.port;

import java.time.Duration;

/**
 * Procedura wydania usługi oceny (ADR-0023, ADR-0025): nowa wersja Lambdy → test dymny bezpośrednio na wersji →
 * przełączenie aliasu {@code champion}. Każdy błąd przed przełączeniem zostawia alias bez zmian.
 *
 * <p>Wywołania trwają do kilku minut (zimny start nowej wersji) — wywołujący uruchamia je poza wątkiem żądania HTTP.
 * Rodzaje {@code code} i {@code config} — issue #57.
 */
public interface InferenceReleasePort {

    /**
     * {@code promote} (UC-A8): obraz championa + model challengera.
     *
     * @throws ReleaseConflictException  funkcja albo alias zmienione w trakcie (RevisionId)
     * @throws SmokeTestFailedException nowa wersja nie przeszła testu dymnego
     * @throws ExternalServiceException inny błąd AWS
     */
    ReleaseResult promote(PromoteRequest request);

    /**
     * {@code rollback} (UC-A9): przełączenie aliasu na istniejącą wersję po teście dymnym.
     *
     * @throws IllegalArgumentException  wersja nie istnieje albo nie jest liczbą
     * @throws ReleaseConflictException  alias zmieniony w trakcie
     * @throws SmokeTestFailedException wersja docelowa nie przeszła testu dymnego
     */
    ReleaseResult rollback(String targetVersion);

    /**
     * @param modelUri    prefiks modelu challengera, np. {@code s3://…/models/v2/}
     * @param modelSha256 SHA-256 {@code checksums.json} challengera; {@code null} — wersja bez {@code MODEL_SHA256}
     */
    record PromoteRequest(String modelUri, String modelSha256) {
        public PromoteRequest {
            if (modelUri == null || !modelUri.startsWith("s3://") || !modelUri.endsWith("/")) {
                throw new IllegalArgumentException("modelUri musi mieć postać s3://<bucket>/models/<wersja>/: " + modelUri);
            }
        }
    }

    /**
     * @param version         wersja, na którą wskazuje teraz alias
     * @param previousVersion wersja aliasu przed wydaniem (cel ewentualnego rollbacku)
     * @param imageUri        obraz nowej wersji
     * @param modelUri        model nowej wersji
     * @param elapsed         czas całej procedury
     */
    record ReleaseResult(String version, String previousVersion, String imageUri, String modelUri, Duration elapsed) {
    }

    class ReleaseConflictException extends ExternalServiceException {
        public ReleaseConflictException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    class SmokeTestFailedException extends ExternalServiceException {
        public SmokeTestFailedException(String message) {
            super(message);
        }
    }
}
