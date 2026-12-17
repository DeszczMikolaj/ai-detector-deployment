package detector.admin.application.view;

import java.util.Map;

/** Pochodzenie próbki AI (generator, tryb, wersja szablonu, parametry generacji). */
public record LineageRow(long sampleId, String generator, String mode, String templateVersion,
                         Map<String, Object> params) {

    public LineageRow {
        params = Map.copyOf(params);
    }
}
