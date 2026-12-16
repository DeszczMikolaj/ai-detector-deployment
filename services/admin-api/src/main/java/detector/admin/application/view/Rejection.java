package detector.admin.application.view;

import java.time.OffsetDateTime;
import java.util.Objects;

/** Odrzucenie próbki: powód z zamkniętej listy, komentarz (wymagany dla {@link RejectionReason#OTHER}), kto i kiedy. */
public record Rejection(RejectionReason reason, String comment, String by, OffsetDateTime at) {

    public Rejection {
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(at, "at");
    }
}
