package detector.admin.persistence.adminui;

import detector.admin.application.port.ArtifactStorePort;
import detector.admin.application.port.EvaluationReportPort;
import detector.admin.application.port.ExternalServiceException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@link EvaluationReportPort} na raportach w S3 (S8). Adres raportu bierze z {@code ml.evaluation_report.report_s3_uri}
 * (kontrakt: {@code runs/{run_id}/evaluate/report.json}), czyta przez {@link ArtifactStorePort} (tylko
 * {@code GetObject}), sprawdza SHA-256 z {@code report_sha256} i trzyma wynik w pamięci po skrócie raportu. Raport o
 * danym skrócie się nie zmienia, więc cache nie wymaga unieważniania, a nowszy raport tej samej wersji ma inny skrót.
 * Brak i błędy nie są zapamiętywane. Adres spoza bucketu artefaktów albo spoza postaci z kontraktu, plik większy niż
 * {@link #MAX_BYTES}, inny skrót albo treść niezgodna z kontraktem — pusto i wpis w logu (bez treści).
 *
 * <p>Limit rozmiaru działa po odczycie, bo {@link ArtifactStorePort#read} zwraca cały obiekt. Odczyt z limitem przed
 * buforowaniem wymaga zmiany portu (M02, M. Deszcz) — opis w PR #105.
 */
@Component
@Profile("!fake")
public class S3EvaluationReports implements EvaluationReportPort {

    /** Raport z fikstur kontraktu ma ok. 7 KB; limit chroni pamięć panelu przed błędnym plikiem. */
    static final int MAX_BYTES = 1024 * 1024;

    /** Klucz raportu według {@code contracts/pipeline/README.md}. */
    static final Pattern REPORT_KEY = Pattern.compile("runs/[1-9][0-9]{0,18}/evaluate/report\\.json");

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
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT e.report_s3_uri, e.report_sha256 FROM ml.evaluation_report e
                JOIN ml.model_registry r ON r.id = e.challenger_model_id
                WHERE r.model_version = :version
                ORDER BY e.created_at DESC, e.id DESC LIMIT 1""", Map.of("version", modelVersion));
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        String uri = (String) rows.getFirst().get("report_s3_uri");
        String sha256 = ((String) rows.getFirst().get("report_sha256")).strip();
        ReportDetails cached = cache.get(sha256);
        return cached != null ? Optional.of(cached) : load(modelVersion, uri, sha256);
    }

    private Optional<ReportDetails> load(String modelVersion, String uri, String sha256) {
        if (!uri.startsWith(bucketPrefix)) {
            return skip(modelVersion, "report_outside_bucket");
        }
        String key = uri.substring(bucketPrefix.length());
        if (!REPORT_KEY.matcher(key).matches()) {
            return skip(modelVersion, "report_key_outside_contract");
        }
        byte[] content;
        try {
            content = artifacts.read(key);
        } catch (ExternalServiceException | IllegalArgumentException e) {
            return skip(modelVersion, "report_unreadable:" + e.getClass().getSimpleName());
        }
        if (content.length > MAX_BYTES) {
            return skip(modelVersion, "report_too_large");
        }
        if (!sha256(content).equals(sha256)) {
            return skip(modelVersion, "report_checksum_mismatch");
        }
        ReportDetails details;
        try {
            details = EvaluationReportReader.read(content, modelVersion);
        } catch (RuntimeException e) {
            return skip(modelVersion, "report_invalid:" + e.getClass().getSimpleName());
        }
        cache.put(sha256, details);
        return Optional.of(details);
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Optional<ReportDetails> skip(String modelVersion, String reason) {
        log.atWarn().addKeyValue("event", "evaluation_report_skipped").addKeyValue("model_version", modelVersion)
                .addKeyValue("reason", reason).log("Raport ewaluacji z S3 pominięty");
        return Optional.empty();
    }
}
