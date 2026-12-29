package detector.admin.application.port;

import detector.admin.application.view.RejectionReason;
import java.util.Objects;

/**
 * Decyzja o odrzuceniu próbki: powód z zamkniętej listy (schemat R02) i komentarz, wymagany dla
 * {@link RejectionReason#OTHER}.
 */
public record RejectDecision(RejectionReason reason, String comment) {

    public RejectDecision {
        if (reason == null) {
            throw ValidationException.of("reason", "REQUIRED");
        }
        comment = comment == null || comment.isBlank() ? null : comment.strip();
        if (reason == RejectionReason.OTHER && comment == null) {
            throw ValidationException.of("comment", "REQUIRED");
        }
        if (comment != null && comment.indexOf('\0') >= 0) {
            throw ValidationException.of("comment", "ENCODING");
        }
        if (comment != null && comment.length() > NewSample.MAX_FIELD_CHARS) {
            throw ValidationException.of("comment", "TOO_LONG");
        }
    }

    public static RejectDecision of(RejectionReason reason) {
        return new RejectDecision(Objects.requireNonNull(reason, "reason"), null);
    }
}
