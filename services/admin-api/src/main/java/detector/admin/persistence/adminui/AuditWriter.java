package detector.admin.persistence.adminui;

import detector.admin.application.audit.CurrentActor;
import detector.admin.persistence.core.AuditLog;
import detector.admin.persistence.core.AuditLogRepository;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Wpis do {@code core.audit_log} (tylko dopisywanie, tab. 29) w transakcji operacji, którą opisuje. Szczegóły nigdy
 * nie zawierają tekstu próbki (ADR-0006): najwyżej jego {@code text_sha256} i długość.
 */
@Component
public class AuditWriter {

    /** Akcje panelu; te same nazwy co w atrapach P03, żeby filtr dziennika działał tak samo. */
    public static final String SAMPLE_ADDED = "SAMPLE_ADDED";
    public static final String SAMPLES_IMPORTED = "SAMPLES_IMPORTED";
    public static final String SAMPLE_APPROVED = "SAMPLE_APPROVED";
    public static final String SAMPLE_REJECTED = "SAMPLE_REJECTED";
    public static final String SAMPLES_BULK_APPROVED = "SAMPLES_BULK_APPROVED";
    public static final String SAMPLES_BULK_REJECTED = "SAMPLES_BULK_REJECTED";
    public static final String MODEL_PROMOTION_STARTED = "MODEL_PROMOTION_STARTED";
    public static final String MODEL_ROLLBACK_STARTED = "MODEL_ROLLBACK_STARTED";
    public static final String MODEL_REJECTED = "MODEL_REJECTED";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final AuditLogRepository audit;
    private final CurrentActor actor;

    public AuditWriter(AuditLogRepository audit, CurrentActor actor) {
        this.audit = audit;
        this.actor = actor;
    }

    public void write(String action, String targetType, Object targetId, Map<String, ?> details) {
        audit.save(new AuditLog(actor.userId().orElse(null), action, targetType,
                targetId == null ? null : targetId.toString(),
                details == null || details.isEmpty() ? null : JSON.writeValueAsString(details)));
    }
}
