package detector.admin.web.ui;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Polskie formaty liczb i dat w szablonach: przecinek dziesiętny, czas w strefie Europe/Warsaw, kreska dla braku
 * wartości. Formatowanie, nie interpretacja — progi i kategorie przychodzą z danych (zasada 5).
 */
public final class Formats {

    static final ZoneId ZONE = ZoneId.of("Europe/Warsaw");
    private static final Locale POLISH = Texts.POLISH;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", POLISH);
    static final String MISSING = "—";

    private Formats() {
    }

    public static String dateTime(OffsetDateTime value) {
        return value == null ? MISSING : DATE_TIME.format(value.atZoneSameInstant(ZONE));
    }

    /** Czas w atrybucie {@code datetime} elementu {@code <time>} (ISO 8601 z przesunięciem). */
    public static String isoDateTime(OffsetDateTime value) {
        return value == null ? null : value.toString();
    }

    public static String decimal(Double value, int digits) {
        return value == null ? MISSING : String.format(POLISH, "%." + digits + "f", value);
    }

    public static String integer(Number value) {
        return value == null ? MISSING : String.format(POLISH, "%,d", value.longValue());
    }
}
