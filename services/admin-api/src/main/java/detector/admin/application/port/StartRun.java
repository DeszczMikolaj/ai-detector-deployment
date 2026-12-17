package detector.admin.application.port;

/**
 * Start uruchomienia douczania (A5). Klucz idempotencji przekazuje się osobno ({@link RunPort#start}).
 *
 * @param generatorId     generator z katalogu ({@code LlmCatalogEntry.id})
 * @param templateId      szablon promptu
 * @param templateVersion wersja szablonu, od 1
 * @param queue           kolejka AWS Batch (ADR-0010)
 */
public record StartRun(long generatorId, String templateId, int templateVersion, JobQueue queue) {

    public StartRun {
        if (templateId == null || templateId.isBlank()) {
            throw ValidationException.of("templateId", "REQUIRED");
        }
        if (templateVersion < 1) {
            throw ValidationException.of("templateVersion", "OUT_OF_RANGE");
        }
        if (queue == null) {
            throw ValidationException.of("queue", "REQUIRED");
        }
    }
}
