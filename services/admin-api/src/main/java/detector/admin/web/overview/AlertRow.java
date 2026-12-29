package detector.admin.web.overview;

import detector.admin.application.view.AlertItem;
import detector.admin.application.view.Severity;
import detector.admin.web.ui.Texts;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Alert przygotowany do widoku. Tytuł pochodzi z katalogu komunikatów ({@code alert.code.<KOD>}); kod spoza katalogu
 * dostaje neutralny tytuł z samym kodem, a treść z portu zostaje opisem. Link tylko do ścieżki panelu
 * ({@code /admin/…}) — inny adres (zewnętrzny, {@code javascript:}, ścieżka bez prefiksu) zostaje tekstem.
 */
public record AlertRow(Severity severity, String code, boolean known, String title, String detail, OffsetDateTime since,
                String href) {

    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");
    private static final Pattern PANEL_PATH = Pattern.compile("/admin(?:[/?#][A-Za-z0-9._~!$&'()*+,;=:@/?#%-]*)?");

    static List<AlertRow> of(List<AlertItem> alerts, Texts texts) {
        return alerts.stream().map(a -> of(a, texts)).toList();
    }

    static AlertRow of(AlertItem alert, Texts texts) {
        String code = alert.code();
        var title = CODE.matcher(code).matches() ? texts.find("alert.code." + code) : Optional.<String>empty();
        String detail = alert.message() == null || alert.message().isBlank() ? null : alert.message();
        return new AlertRow(alert.severity(), code, title.isPresent(),
                title.orElseGet(() -> texts.get("alert.unknown")), detail, alert.since(), panelHref(alert.href()));
    }

    /** Ścieżka panelu albo {@code null}: bez schematu, hosta ({@code //}), odwrotnego ukośnika i spacji. */
    static String panelHref(String href) {
        if (href == null || href.contains("//") || !PANEL_PATH.matcher(href).matches()) {
            return null;
        }
        return href;
    }
}
