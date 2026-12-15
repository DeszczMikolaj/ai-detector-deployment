package detector.admin.application.view;

import java.time.OffsetDateTime;
import java.util.Objects;

/** Karta championa na przeglądzie (A2). Wartości metryk z raportu ewaluacji, z którym model został championem. */
public record ChampionCard(String version, OffsetDateTime promotedAt, double rocAuc, double fprAtAiMin, double aiMin,
                           String testSet, String featureSchemaVersion, String spacyModel) {

    public ChampionCard {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(promotedAt, "promotedAt");
    }
}
