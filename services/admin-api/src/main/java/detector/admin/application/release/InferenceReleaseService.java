package detector.admin.application.release;

import detector.admin.application.port.InferenceReleasePort;
import detector.admin.application.port.InferenceReleasePort.ReleaseResult;
import detector.admin.application.port.ReleaseLogPort;
import detector.admin.application.port.ValidationException;
import detector.admin.application.view.InferenceReleaseRow;
import detector.admin.application.view.ReleaseKind;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

/**
 * Wydania kodu i konfiguracji usługi oceny z panelu (#57, ADR-0025). Żądanie HTTP tylko zakłada wydanie
 * ({@link ReleaseLogPort#start}, jedno naraz), procedurę wykonuje jednowątkowy {@code executor}, bo trwa minuty.
 */
public class InferenceReleaseService {

    /** Pole formularza z tagiem obrazu i kody naruszeń w katalogu komunikatów. */
    public static final String FIELD_TAG = "imageTag";
    public static final String REQUIRED = "REQUIRED";
    public static final String INVALID_FORMAT = "INVALID_FORMAT";

    static final int HISTORY = 20;
    static final String INTERRUPTED = "Przerwane: restart admin-api w trakcie wydania. Sprawdź alias champion.";

    private static final Logger log = LoggerFactory.getLogger(InferenceReleaseService.class);

    private final InferenceReleasePort release;
    private final ReleaseLogPort releases;
    private final Executor executor;

    public InferenceReleaseService(InferenceReleasePort release, ReleaseLogPort releases, Executor executor) {
        this.release = release;
        this.releases = releases;
        this.executor = executor;
    }

    /**
     * @throws ValidationException                                 tag pusty albo w złym formacie
     * @throws detector.admin.application.port.ConflictException trwa inne wydanie
     */
    public long releaseCode(String imageTag) {
        String tag = imageTag == null ? "" : imageTag.strip().toLowerCase(Locale.ROOT);
        if (tag.isEmpty()) {
            throw ValidationException.of(FIELD_TAG, REQUIRED);
        }
        if (!InferenceReleasePort.IMAGE_TAG.matcher(tag).matches()) {
            throw ValidationException.of(FIELD_TAG, INVALID_FORMAT);
        }
        return submit(ReleaseKind.CODE, tag, () -> release.releaseCode(tag));
    }

    /** @throws detector.admin.application.port.ConflictException trwa inne wydanie */
    public long releaseConfig() {
        return submit(ReleaseKind.CONFIG, null, release::releaseConfig);
    }

    public List<InferenceReleaseRow> recent() {
        return releases.recent(HISTORY);
    }

    /** Wydania RUNNING po starcie aplikacji nie mają wykonawcy — zamykane jako przerwane. */
    @EventListener(ApplicationReadyEvent.class)
    public void abandonInterrupted() {
        int abandoned = releases.abandonRunning(INTERRUPTED);
        if (abandoned > 0) {
            log.atWarn().addKeyValue("event", "inference_release_abandoned").addKeyValue("count", abandoned)
                    .log("Zamknięto {} wydanie(a) przerwane restartem", abandoned);
        }
    }

    /** Zatrzymanie aplikacji: nowe wydania odrzucane, trwające kończy się bez czekania kontekstu. */
    public void shutdown() {
        if (executor instanceof ExecutorService service) {
            service.shutdown();
        }
    }

    private long submit(ReleaseKind kind, String tag, Supplier<ReleaseResult> procedure) {
        long id = releases.start(kind, tag);
        try {
            executor.execute(() -> run(id, kind, procedure));
        } catch (RejectedExecutionException e) {
            releases.fail(id, "Wydanie nie wystartowało: aplikacja się zatrzymuje");
        }
        return id;
    }

    private void run(long id, ReleaseKind kind, Supplier<ReleaseResult> procedure) {
        try {
            ReleaseResult result = procedure.get();
            releases.succeed(id, result.previousVersion(), result.version());
            log.atInfo().addKeyValue("event", "inference_release_succeeded").addKeyValue("release_id", id)
                    .addKeyValue("kind", kind.name()).addKeyValue("version", result.version())
                    .log("Wydanie #{} ({}): alias {} → {}", id, kind, result.previousVersion(), result.version());
        } catch (RuntimeException e) {
            releases.fail(id, e.getMessage());
            log.atError().addKeyValue("event", "inference_release_failed").addKeyValue("release_id", id)
                    .addKeyValue("kind", kind.name()).addKeyValue("error_type", e.getClass().getSimpleName())
                    .log("Wydanie #{} ({}) nieudane, alias bez zmian: {}", id, kind, e.getMessage());
        }
    }
}
