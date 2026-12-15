package detector.admin.application.port;

import detector.admin.application.view.SampleStatus;
import detector.admin.application.view.SampleType;

/**
 * Filtr kolejki próbek; {@code null} w polu = bez filtra. Celowo bez wyszukiwania po treści — tekst próbki nie trafia
 * do URL (ADR-0006).
 *
 * @param domain kod domeny ({@code core.domain.code}); pusty napis traktujemy jak {@code null}
 */
public record SampleFilter(SampleStatus status, SampleType type, String domain) {

    public SampleFilter {
        domain = domain == null || domain.isBlank() ? null : domain.strip();
    }

    /** Bez filtrów. */
    public static SampleFilter all() {
        return new SampleFilter(null, null, null);
    }

    /** Tylko próbki o statusie. */
    public static SampleFilter byStatus(SampleStatus status) {
        return new SampleFilter(status, null, null);
    }
}
