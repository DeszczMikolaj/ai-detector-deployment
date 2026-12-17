package detector.admin.persistence.adminui;

import detector.admin.application.audit.CurrentActor;
import detector.admin.application.port.AuditFilter;
import detector.admin.application.port.AuditPort;
import detector.admin.application.port.Pageable;
import detector.admin.application.view.AuditEntry;
import detector.admin.application.view.PageOf;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@link AuditPort} na {@code core.audit_log} (WF-A-12, tab. 30; indeks {@code (at DESC)}). Daty filtra to całe doby
 * czasu polskiego. Cel wpisu w widoku: {@code typ:id}, np. {@code sample:42}, jak w atrapach P03.
 */
@Component
@Profile("!fake")
public class AuditAdapter implements AuditPort {

    static final ZoneId ZONE = ZoneId.of("Europe/Warsaw");

    private static final String SELECT = """
            SELECT a.at, coalesce(u.username, '%s') AS actor, a.action, a.target_type, a.target_id,
                   a.details::text AS details
            FROM core.audit_log a LEFT JOIN core.app_user u ON u.id = a.actor_user_id
            """.formatted(CurrentActor.SYSTEM_NAME);

    private final NamedParameterJdbcTemplate jdbc;

    public AuditAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public PageOf<AuditEntry> audit(AuditFilter filter, Pageable pageable) {
        pageable.requireSortIn(SORT_FIELDS);
        MapSqlParameterSource params = new MapSqlParameterSource();
        List<String> where = new ArrayList<>();
        if (filter.actor() != null) {
            where.add("coalesce(u.username, '" + CurrentActor.SYSTEM_NAME + "') = :actor");
            params.addValue("actor", filter.actor());
        }
        if (filter.action() != null) {
            where.add("a.action = :action");
            params.addValue("action", filter.action());
        }
        if (filter.from() != null) {
            where.add("a.at >= :from");
            params.addValue("from", filter.from().atStartOfDay(ZONE).toOffsetDateTime());
        }
        if (filter.to() != null) {
            where.add("a.at < :to");
            params.addValue("to", filter.to().plusDays(1).atStartOfDay(ZONE).toOffsetDateTime());
        }
        String condition = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
        String direction = pageable.descending() ? "DESC" : "ASC";
        params.addValue("limit", pageable.size()).addValue("offset", pageable.offset());
        List<AuditEntry> items = jdbc.query(SELECT + condition + " ORDER BY a.at " + direction + ", a.id " + direction
                + " LIMIT :limit OFFSET :offset", params, AuditAdapter::entry);
        long total = jdbc.queryForObject("SELECT count(*) FROM core.audit_log a LEFT JOIN core.app_user u "
                + "ON u.id = a.actor_user_id" + condition, params, Long.class);
        return new PageOf<>(items, pageable.page(), pageable.size(), total, pageable.sort());
    }

    /** Najnowsze wpisy do przeglądu stanu (tab. 30: 10 ostatnich). */
    List<AuditEntry> recent(int limit) {
        return jdbc.query(SELECT + " ORDER BY a.at DESC, a.id DESC LIMIT :limit", Map.of("limit", limit),
                AuditAdapter::entry);
    }

    private static AuditEntry entry(ResultSet rs, int i) throws SQLException {
        String targetId = rs.getString("target_id");
        return new AuditEntry(rs.getObject("at", OffsetDateTime.class), rs.getString("actor"), rs.getString("action"),
                rs.getString("target_type") + (targetId == null ? "" : ":" + targetId), rs.getString("details"));
    }
}
