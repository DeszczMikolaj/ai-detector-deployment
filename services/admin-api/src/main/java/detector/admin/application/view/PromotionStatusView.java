package detector.admin.application.view;

import java.util.Objects;
import java.util.Optional;

/**
 * Stan procedury wydania (A11). {@code terminal} musi się zgadzać z {@link PromotionStep#terminal()};
 * {@code lambdaVersion} jest {@code null}, dopóki nowa wersja Lambdy nie powstanie.
 */
public record PromotionStatusView(long id, String fromVersion, String toVersion, PromotionStep step,
                                  boolean terminal, Integer lambdaVersion, Optional<String> error) {

    public PromotionStatusView {
        Objects.requireNonNull(toVersion, "toVersion");
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(error, "error");
        if (terminal != step.terminal()) {
            throw new IllegalArgumentException("terminal=" + terminal + " nie pasuje do kroku " + step);
        }
    }
}
