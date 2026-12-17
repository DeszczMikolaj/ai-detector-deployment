package detector.admin.web.ui;

import java.time.Duration;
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
        return value == null || value.isNaN() ? MISSING : String.format(POLISH, "%." + digits + "f", value);
    }

    /** Różnica ze znakiem: plus albo minus typograficzny (U+2212), np. {@code +0,012}; zero bez znaku. */
    public static String signed(Double value, int digits) {
        if (value == null || value.isNaN()) {
            return MISSING;
        }
        String plain = String.format(POLISH, "%." + digits + "f", Math.abs(value));
        if (plain.chars().allMatch(c -> c == '0' || c == ',')) {
            return plain;
        }
        return (value < 0 ? "\u2212" : "+") + plain;
    }

    /** Udział 0–1 jako procent z niełamliwą spacją przed znakiem procentu. */
    public static String percent(double share, int digits) {
        return String.format(POLISH, "%." + digits + "f", share * 100) + "\u00a0%";
    }

    /** Rozmiar w jednostkach dziesiętnych (B, kB, MB, GB), trzy cyfry znaczące. */
    public static String bytes(long size) {
        String[] units = {"B", "kB", "MB", "GB", "TB"};
        double value = size;
        int unit = 0;
        while (value >= 1000 && unit < units.length - 1) {
            value /= 1000;
            unit++;
        }
        int digits = unit == 0 || value >= 100 ? 0 : value >= 10 ? 1 : 2;
        return String.format(POLISH, "%." + digits + "f", value) + "\u00a0" + units[unit];
    }

    /** Początek sumy kontrolnej do tabel (pełna wartość w {@code title} i do skopiowania). */
    public static String hashPrefix(String hash) {
        if (hash == null) {
            return MISSING;
        }
        return hash.length() <= 12 ? hash : hash.substring(0, 12) + "…";
    }

    /** Czas trwania: {@code 42 s}, {@code 3 min 05 s}, {@code 1 h 02 min}; ujemny jak zero. */
    public static String duration(Duration value) {
        long seconds = Math.max(0, value.getSeconds());
        if (seconds < 60) {
            return seconds + " s";
        }
        if (seconds < 3600) {
            return String.format(POLISH, "%d min %02d s", seconds / 60, seconds % 60);
        }
        return String.format(POLISH, "%d h %02d min", seconds / 3600, seconds % 3600 / 60);
    }

    public static String integer(Number value) {
        return value == null ? MISSING : String.format(POLISH, "%,d", value.longValue());
    }
}
