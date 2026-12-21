package detector.admin.persistence.adminui;

import detector.admin.application.port.ArtifactStorePort;
import detector.admin.application.port.EvaluationReportPort;
import detector.admin.application.port.ExternalServiceException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@link EvaluationReportPort} na raportach w S3 (S8). Adres raportu bierze z {@code ml.evaluation_report.report_s3_uri}
 * (kontrakt: {@code runs/{run_id}/evaluate/report.json}), czyta przez {@link ArtifactStorePort} (tylko
 * {@code GetObject}) i trzyma wynik w pamięci po wersji modelu. Raport wersji jest niezmienny, więc cache nie wymaga
 * unieważniania; brak i błędy nie są zapamiętywane, żeby raport zapisany później był widoczny. Adres spoza bucketu
 * artefaktów, plik większy niż {@link #MAX_BYTES} albo niezgodny z kontraktem — pusto i wpis w logu (bez treści).
 */
@Component
@Profile("!fake")
public class S3EvaluationReports implements EvaluationReportPort {

    /** Raport z fikstur kontraktu ma ok. 7 KB; limit chroni pamięć panelu przed błędnym plikiem. */
    static final int MAX_BYTES = 1024 * 1024;

    private static final Logger log = LoggerFactory.getLogger(S3EvaluationReports.class);

    private final NamedParameterJdbcTemplate jdbc;
    private final ArtifactStorePort artifacts;
    private final String bucketPrefix;
    private final Map<String, ReportDetails> cache = new ConcurrentHashMap<>();

    public S3EvaluationReports(NamedParameterJdbcTemplate jdbc, ArtifactStorePort artifacts,
                               @Value("${detector.aws.artifacts-bucket}") String bucket) {
        this.jdbc = jdbc;
        this.artifacts = artifacts;
        this.bucketPrefix = "s3://" + bucket + "/";
    }

    @Override
    public Optional<ReportDetails> details(String modelVersion) {
        ReportDetails cached = cache.get(modelVersion);
        if (cached != null) {
            return Optional.of(cached);
        }
        Optional<String> uri = jdbc.queryForList("""
                SELECT e.report_s3_uri FROM ml.evaluation_report e
                JOIN ml.model_registry r ON r.id = e.challenger_model_id
                WHERE r.model_version = :version
                ORDER BY e.created_at DESC, e.id DESC LIMIT 1""", Map.of("version", modelVersion), String.class)
                .stream().findFirst();
        return uri.flatMap(u -> load(modelVersion, u));
    }

    private Optional<ReportDetails> load(String modelVersion, String uri) {
        if (!uri.startsWith(bucketPrefix)) {
            return skip(modelVersion, "report_outside_bucket");
        }
        byte[] content;
        try {
            content = artifacts.read(uri.substring(bucketPrefix.length()));
        } catch (ExternalServiceException | IllegalArgumentException e) {
            return skip(modelVersion, "report_unreadable:" + e.getClass().getSimpleName());
        }
        if (content.length > MAX_BYTES) {
            return skip(modelVersion, "report_too_large");
        }
        ReportDetails details;
        try {
            details = EvaluationReportReader.read(content, modelVersion);
        } catch (RuntimeException e) {
            return skip(modelVersion, "report_invalid:" + e.getClass().getSimpleName());
        }
        cache.put(modelVersion, details);
        return Optional.of(details);
    }

    private static Optional<ReportDetails> skip(String modelVersion, String reason) {
        log.atWarn().addKeyValue("event", "evaluation_report_skipped").addKeyValue("model_version", modelVersion)
                .addKeyValue("reason", reason).log("Raport ewaluacji z S3 pominięty");
        return Optional.empty();
    }
}
