package detector.admin.application.view;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Szczegóły próbki (A4) — jedyny rekord z tekstem próbki. {@link #toString()} pomija tekst, żeby przypadkowe
 * zalogowanie rekordu nie ujawniło treści (ADR-0006).
 */
public record SampleDetail(SampleRow row, String sourceRef, String note, String text, String textHash,
                           Optional<Rejection> rejection, Optional<LineageRow> origin, List<LineageRow> derived) {

    public SampleDetail {
        Objects.requireNonNull(row, "row");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(textHash, "textHash");
        Objects.requireNonNull(rejection, "rejection");
        Objects.requireNonNull(origin, "origin");
        derived = List.copyOf(derived);
    }

    @Override
    public String toString() {
        return "SampleDetail[id=" + row.id() + ", textHash=" + textHash + ", chars=" + text.length() + "]";
    }
}
