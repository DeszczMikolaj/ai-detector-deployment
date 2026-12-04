package detector.admin.application.port;

import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Zlecenie joba AWS Batch. Kształt {@code parameters} dla poszczególnych etapów (generate, validate, extract,
 * train, evaluate) określa kontrakt R01 w {@code contracts/}.
 *
 * @param jobName       nazwa joba: litery, cyfry, '-' i '_', do 128 znaków (ograniczenie AWS Batch)
 * @param queue         kolejka
 * @param jobDefinition nazwa definicji zadania (np. {@code ai-text-detector-generate}) — opcjonalnie z rewizją
 * @param parameters    parametry podstawiane w poleceniu kontenera ({@code Ref::nazwa})
 */
public record BatchJobRequest(String jobName, JobQueue queue, String jobDefinition, Map<String, String> parameters) {

    private static final Pattern JOB_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,127}");

    public BatchJobRequest {
        Objects.requireNonNull(jobName, "jobName");
        Objects.requireNonNull(queue, "queue");
        Objects.requireNonNull(jobDefinition, "jobDefinition");
        if (!JOB_NAME.matcher(jobName).matches()) {
            throw new IllegalArgumentException("Niepoprawna nazwa joba Batch: " + jobName);
        }
        parameters = parameters == null ? Map.of() : Map.copyOf(parameters);
    }
}
