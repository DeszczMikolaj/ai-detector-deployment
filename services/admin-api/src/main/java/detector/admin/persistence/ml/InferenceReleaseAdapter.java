package detector.admin.persistence.ml;

import detector.admin.application.audit.CurrentActor;
import detector.admin.application.port.ConflictException;
import detector.admin.application.port.ReleaseLogPort;
import detector.admin.application.view.InferenceReleaseRow;
import detector.admin.application.view.ReleaseKind;
import detector.admin.application.view.ReleaseStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@link ReleaseLogPort} na {@code ml.inference_release} (V9) i {@code core.audit_log}. Każda zmiana stanu wydania
 * i jej wpis w dzienniku są w jednej transakcji; wpis końcowy ma aktora z wydania, bo kończy je wątek bez sesji.
 */
@Component
@Profile("!fake")
public class InferenceReleaseAdapter implements ReleaseLogPort {

    /** Akcje w dzienniku audytu. */
    public static final String RELEASE_STARTED = "INFERENCE_RELEASE_STARTED";
    public static final String RELEASE_SUCCEEDED = "INFERENCE_RELEASE_SUCCEEDED";
    public static final String RELEASE_FAILED = "INFERENCE_RELEASE_FAILED";

    static final int MAX_ERROR = 1000;

    private static final String SELECT = """
            SELECT r.id, r.kind, r.image_tag, r.status, r.from_version, r.to_version, r.error,
                   coalesce(u.username, '%s') AS actor, r.started_at, r.finished_at
            FROM ml.inference_release r LEFT JOIN core.app_user u ON u.id = r.actor_user_id
            """.formatted(CurrentActor.SYSTEM_NAME);

    private static final String AUDIT_FINISH = """
            INSERT INTO core.audit_log (actor_user_id, action, target_type, target_id, details)
            SELECT actor_user_id, :action, 'inference_release', id::text,
                   jsonb_strip_nulls(jsonb_build_object('kind', kind, 'image_tag', image_tag,
                                                        'from_version', from_version, 'to_version', to_version))
            FROM ml.inference_release WHERE id = :id
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final CurrentActor actor;

    public InferenceReleaseAdapter(NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactions,
                                   CurrentActor actor) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactions);
        this.actor = actor;
    }

    @Override
    public long start(ReleaseKind kind, String imageTag) {
        Map<String, Object> params = new HashMap<>();
        params.put("kind", kind.name().toLowerCase(Locale.ROOT));
        params.put("tag", imageTag);
        params.put("actor", actor.userId().orElse(null));
        try {
            return tx.execute(s -> {
                long id = jdbc.queryForObject("""
                        INSERT INTO ml.inference_release (kind, image_tag, actor_user_id)
                        VALUES (:kind, :tag, :actor) RETURNING id""", params, Long.class);
                params.put("id", id);
                params.put("action", RELEASE_STARTED);
                jdbc.update(AUDIT_FINISH, params);
                return id;
            });
        } catch (DuplicateKeyException e) {
            throw new ConflictException(ConflictException.INVALID_STATE, "Trwa inne wydanie usługi oceny");
        }
    }

    @Override
    public void succeed(long id, String fromVersion, String toVersion) {
        Map<String, Object> params = new HashMap<>();
        params.put("id", id);
        params.put("from", fromVersion);
        params.put("to", toVersion);
        tx.executeWithoutResult(s -> {
            jdbc.update("""
                    UPDATE ml.inference_release
                    SET status = 'SUCCEEDED', from_version = :from, to_version = :to, finished_at = now()
                    WHERE id = :id AND status = 'RUNNING'""", params);
            jdbc.update(AUDIT_FINISH, Map.of("id", id, "action", RELEASE_SUCCEEDED));
        });
    }

    @Override
    public void fail(long id, String error) {
        tx.executeWithoutResult(s -> {
            jdbc.update("""
                    UPDATE ml.inference_release SET status = 'FAILED', error = :error, finished_at = now()
                    WHERE id = :id AND status = 'RUNNING'""", Map.of("id", id, "error", truncate(error)));
            jdbc.update(AUDIT_FINISH, Map.of("id", id, "action", RELEASE_FAILED));
        });
    }

    @Override
    public int abandonRunning(String error) {
        Integer abandoned = tx.execute(s -> {
            List<Long> ids = jdbc.queryForList("""
                    UPDATE ml.inference_release SET status = 'FAILED', error = :error, finished_at = now()
                    WHERE status = 'RUNNING' RETURNING id""", Map.of("error", truncate(error)), Long.class);
            ids.forEach(id -> jdbc.update(AUDIT_FINISH, Map.of("id", id, "action", RELEASE_FAILED)));
            return ids.size();
        });
        return abandoned == null ? 0 : abandoned;
    }

    @Override
    public Optional<String> running() {
        return jdbc.query(SELECT + " WHERE r.status = 'RUNNING'", Map.of(), InferenceReleaseAdapter::row).stream()
                .findFirst()
                .map(r -> "wydanie usługi oceny #" + r.id() + " (" + r.kind().name().toLowerCase(Locale.ROOT) + ")");
    }

    @Override
    public List<InferenceReleaseRow> recent(int limit) {
        return jdbc.query(SELECT + " ORDER BY r.started_at DESC, r.id DESC LIMIT :limit", Map.of("limit", limit),
                InferenceReleaseAdapter::row);
    }

    static String truncate(String error) {
        String value = error == null || error.isBlank() ? "brak opisu błędu" : error;
        return value.length() > MAX_ERROR ? value.substring(0, MAX_ERROR) : value;
    }

    private static InferenceReleaseRow row(ResultSet rs, int i) throws SQLException {
        Timestamp finished = rs.getTimestamp("finished_at");
        return new InferenceReleaseRow(rs.getLong("id"),
                ReleaseKind.valueOf(rs.getString("kind").toUpperCase(Locale.ROOT)), rs.getString("image_tag"),
                ReleaseStatus.valueOf(rs.getString("status")), rs.getString("from_version"),
                rs.getString("to_version"), rs.getString("error"), rs.getString("actor"),
                rs.getTimestamp("started_at").toInstant(), finished == null ? null : finished.toInstant());
    }
}
