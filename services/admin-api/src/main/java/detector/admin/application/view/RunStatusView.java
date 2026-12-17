package detector.admin.application.view;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Stan uruchomienia (A6/A7). {@code version} — wersja stanu do pollingu; {@code terminal} musi się zgadzać ze
 * {@link RunStatus#terminal()} (kontroler kończy wtedy polling kodem 286).
 */
public record RunStatusView(long id, long version, RunStatus status, boolean terminal, List<RunStep> steps,
                            String generator, String mode, String templateVersion, String queue,
                            OffsetDateTime createdAt, String createdBy, Optional<String> failure) {

    public RunStatusView {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(failure, "failure");
        if (terminal != status.terminal()) {
            throw new IllegalArgumentException("terminal=" + terminal + " nie pasuje do statusu " + status);
        }
        steps = List.copyOf(steps);
    }
}
