package detector.admin.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Wpis logu ocen ({@code contracts/pipeline/inference-log.v1.schema.json}) po sprawdzeniu przez
 * {@link InferenceLogParser}. Zawiera wyłącznie pola kontraktu, więc dodatkowe pole wiadomości, np. tekst klienta,
 * nie ma jak trafić do bazy (ADR-0006). Przy odrzuceniu ({@code errorCode != null}) pola wyniku są {@code null},
 * a listy cech puste.
 */
public record InferenceLogMessage(
        Instant createdAt,
        UUID requestId,
        String modelVersion,
        String featureSchemaVersion,
        String textSha256,
        int charCount,
        Integer tokenCount,
        String errorCode,
        Double aiProbability,
        Double logit,
        String category,
        Boolean outOfDistribution,
        List<String> oodFeatures,
        List<String> topFeatures,
        List<Double> features,
        Integer windowCount,
        Boolean mixedContentFlag,
        boolean coldStart,
        int processingMs) {

    public InferenceLogMessage {
        oodFeatures = List.copyOf(oodFeatures);
        topFeatures = List.copyOf(topFeatures);
        features = features == null ? null : List.copyOf(features);
    }

    public boolean rejected() {
        return errorCode != null;
    }
}
