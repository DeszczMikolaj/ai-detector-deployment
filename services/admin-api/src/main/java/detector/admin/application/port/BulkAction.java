package detector.admin.application.port;

import java.util.Objects;

/** Akcja zbiorcza na zaznaczonych próbkach (A3): zatwierdzenie albo odrzucenie z jednym powodem dla wszystkich. */
public sealed interface BulkAction {

    /** Najwięcej próbek w jednej akcji — rozmiar strony kolejki. */
    int MAX_IDS = Pageable.MAX_SIZE;

    static BulkAction approve() {
        return Approve.INSTANCE;
    }

    static BulkAction reject(RejectDecision decision) {
        return new Reject(decision);
    }

    /** Zatwierdzenie próbek oczekujących. */
    enum Approve implements BulkAction {
        INSTANCE
    }

    /** Odrzucenie próbek oczekujących. */
    record Reject(RejectDecision decision) implements BulkAction {

        public Reject {
            Objects.requireNonNull(decision, "decision");
        }
    }
}
