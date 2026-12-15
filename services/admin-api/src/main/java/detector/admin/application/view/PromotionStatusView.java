package detector.admin.application.view;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Optional;

/**
 * Stan procedury wydania (A11), odwzorowanie wiersza {@code ml.model_promotion}. Konstruktor powtarza ograniczenia
 * tabeli: {@code terminal == status.terminal()}, {@code finishedAt} jest obecne dokładnie po zakończeniu i nie wcześniej
 * niż {@code startedAt}, {@code FAILED} ma komunikat błędu, {@code IMPORT} nie ma wersji źródłowej, a pozostałe rodzaje
 * mają wersję różną od docelowej. {@code lambdaVersion} jest {@code null}, dopóki release-client jej nie zwróci.
 */
public record PromotionStatusView(long id, PromotionKind kind, String fromVersion, String toVersion,
                                  PromotionStatus status, boolean terminal, Integer lambdaVersion,
                                  Optional<String> error, OffsetDateTime startedAt,
                                  Optional<OffsetDateTime> finishedAt) {

    public PromotionStatusView {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(toVersion, "toVersion");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(error, "error");
        Objects.requireNonNull(startedAt, "startedAt");
        Objects.requireNonNull(finishedAt, "finishedAt");
        if (terminal != status.terminal()) {
            throw new IllegalArgumentException("terminal=" + terminal + " nie pasuje do stanu " + status);
        }
        if (finishedAt.isPresent() != terminal) {
            throw new IllegalArgumentException("finishedAt musi być obecne dokładnie dla stanu końcowego");
        }
        if (finishedAt.isPresent() && finishedAt.get().isBefore(startedAt)) {
            throw new IllegalArgumentException("finishedAt przed startedAt");
        }
        if (status == PromotionStatus.FAILED && error.isEmpty()) {
            throw new IllegalArgumentException("FAILED wymaga komunikatu błędu");
        }
        if ((kind == PromotionKind.IMPORT) != (fromVersion == null)) {
            throw new IllegalArgumentException("fromVersion jest puste dokładnie dla IMPORT");
        }
        if (toVersion.equals(fromVersion)) {
            throw new IllegalArgumentException("fromVersion i toVersion muszą się różnić");
        }
        if (lambdaVersion != null && lambdaVersion <= 0) {
            throw new IllegalArgumentException("lambdaVersion musi być dodatnie");
        }
    }
}
