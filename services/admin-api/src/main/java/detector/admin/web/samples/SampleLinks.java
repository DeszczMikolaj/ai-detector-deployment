package detector.admin.web.samples;

import java.util.regex.Pattern;

/**
 * Link do istniejącej próbki przy duplikacie. Widok nie wstawia adresu z portu wprost: bierze z niego tylko numer
 * próbki i buduje własny adres panelu. Adapter i atrapa podają {@code /admin/samples/{id}}; każdy inny adres jest
 * pomijany.
 */
final class SampleLinks {

    private static final Pattern SAMPLE = Pattern.compile("/admin/samples/([0-9]{1,18})");

    private SampleLinks() {
    }

    static String fromPortHref(String href) {
        if (href == null) {
            return null;
        }
        var matcher = SAMPLE.matcher(href);
        return matcher.matches() ? detail(Long.parseLong(matcher.group(1))) : null;
    }

    static String detail(long id) {
        return "/admin/samples/" + id;
    }
}
