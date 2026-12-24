package detector.admin.events;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Zapis logu ocen do {@code obs.inference_log} (etap IV, tab. 24, rys. 25). Duplikat z SQS, czyli ponowne dostarczenie
 * tej samej wiadomości, odrzuca klucz główny {@code (created_at, request_id)}: {@code ON CONFLICT DO NOTHING}.
 * Ograniczenia tabeli ({@code inference_log_outcome}, wzorce kolumn) są ostatnią linią obrony za
 * {@link InferenceLogParser}.
 */
public class InferenceLogStore {

    /** Wynik zapisu jednej wiadomości. */
    public enum Outcome {
        STORED,
        DUPLICATE
    }

    private static final String INSERT = """
            INSERT INTO obs.inference_log (created_at, request_id, model_version, feature_schema_version, text_sha256,
                char_count, token_count, error_code, ai_probability, logit, category, out_of_distribution,
                ood_features, top_features, features, window_count, mixed_content_flag, cold_start, processing_ms)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (created_at, request_id) DO NOTHING""";

    private final JdbcTemplate jdbc;
    private final Map<String, Optional<List<String>>> featureNames = new ConcurrentHashMap<>();

    public InferenceLogStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Nazwy cech wersji schematu w kolejności wektora; schematy są niezmienne, więc wynik trafia do pamięci. */
    public Optional<List<String>> featureNames(String version) {
        Optional<List<String>> cached = featureNames.get(version);
        if (cached != null) {
            return cached;
        }
        List<List<String>> rows = jdbc.query("SELECT feature_names FROM core.feature_schema WHERE version = ?",
                (rs, i) -> List.of((String[]) rs.getArray(1).getArray()), version);
        Optional<List<String>> result = rows.stream().findFirst();
        result.ifPresent(names -> featureNames.put(version, result));
        return result;
    }

    public Outcome insert(InferenceLogMessage m) {
        int rows = jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(INSERT);
            ps.setTimestamp(1, Timestamp.from(m.createdAt()));
            ps.setObject(2, m.requestId());
            ps.setString(3, m.modelVersion());
            ps.setString(4, m.featureSchemaVersion());
            ps.setString(5, m.textSha256());
            ps.setInt(6, m.charCount());
            ps.setObject(7, m.tokenCount(), Types.INTEGER);
            ps.setString(8, m.errorCode());
            ps.setObject(9, m.aiProbability(), Types.DOUBLE);
            ps.setObject(10, m.logit(), Types.DOUBLE);
            ps.setString(11, m.category());
            ps.setObject(12, m.outOfDistribution(), Types.BOOLEAN);
            ps.setArray(13, textArray(con, m.oodFeatures()));
            ps.setArray(14, textArray(con, m.topFeatures()));
            ps.setArray(15, m.features() == null ? null
                    : con.createArrayOf("float8", m.features().toArray(Double[]::new)));
            ps.setObject(16, m.windowCount(), Types.INTEGER);
            ps.setObject(17, m.mixedContentFlag(), Types.BOOLEAN);
            ps.setBoolean(18, m.coldStart());
            ps.setInt(19, m.processingMs());
            return ps;
        });
        return rows == 1 ? Outcome.STORED : Outcome.DUPLICATE;
    }

    private static Array textArray(Connection con, List<String> values) throws SQLException {
        return con.createArrayOf("text", values.toArray(String[]::new));
    }
}
