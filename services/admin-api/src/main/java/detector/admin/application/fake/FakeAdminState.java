package detector.admin.application.fake;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.NotFoundException;
import detector.admin.application.view.AuditEntry;
import detector.admin.application.view.LlmCatalogEntry;
import detector.admin.application.view.ModelStatus;
import detector.admin.application.view.RunStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Wspólny stan atrap. Każda zmiana podbija wersję stanu ({@link #bump()}), od której zależy polling
 * ({@code sinceVersion}). Czas płynie razem z wersją: {@link #now()} = start demo + 10 s × wersja — deterministycznie
 * i z rosnącymi znacznikami czasu. Porty synchronizują się na tym obiekcie.
 */
final class FakeAdminState {

    static final ZoneId ZONE = ZoneId.of("Europe/Warsaw");
    static final Instant DEMO_START = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, ZONE).toInstant();
    static final String ACTOR = "admin.demo";
    /** Minimalna liczba zatwierdzonych próbek ludzkich do startu uruchomienia (ustawienie panelu w atrapie). */
    static final int REQUIRED_SAMPLES = 5;

    private final Clock clock;
    private final int runTickEvery;
    private long version = 1;
    private long formCounter;
    /** Jedna porcja generacji pada ({@link FakeProperties#failingChunk()}). */
    boolean failingChunk = true;

    final Map<Long, FakeSample> samples = new LinkedHashMap<>();
    final Map<String, Long> sampleByHash = new HashMap<>();
    final Map<Long, FakeRun> runs = new LinkedHashMap<>();
    final Map<String, FakeModel> models = new LinkedHashMap<>();
    final Map<Long, FakePromotion> promotions = new LinkedHashMap<>();
    final List<LlmCatalogEntry> catalog = new ArrayList<>();
    final List<AuditEntry> audit = new ArrayList<>();
    private final Map<UUID, Remembered> idempotency = new HashMap<>();
    long nextSampleId = 1;
    long nextRunId = 1;
    long nextPromotionId = 1;

    FakeAdminState(Clock clock, int runTickEvery) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.runTickEvery = new FakeProperties(runTickEvery).runTickEvery();
    }

    /** Stan z danymi demonstracyjnymi i stałym zegarem (14.12.2026, 9:00, Warszawa). */
    static FakeAdminState demo(int runTickEvery) {
        var state = new FakeAdminState(Clock.fixed(DEMO_START, ZONE), runTickEvery);
        FakeDemoData.load(state);
        return state;
    }

    int runTickEvery() {
        return runTickEvery;
    }

    /**
     * Reguła ticku: czy {@code calls}-te odczytanie stanu przesuwa uruchomienie (lub procedurę wydania) o krok.
     * Co {@code runTickEvery}-te wywołanie — przy domyślnym 2 co drugi odczyt zwraca zmianę, a co drugi 204.
     */
    boolean shouldAdvance(int calls) {
        return calls > 0 && calls % runTickEvery == 0;
    }

    long version() {
        return version;
    }

    /** Odnotowuje zmianę stanu i zwraca nową wersję. */
    long bump() {
        return ++version;
    }

    OffsetDateTime now() {
        return OffsetDateTime.ofInstant(clock.instant().plusSeconds(10 * version), ZONE);
    }

    /** Chwila sprzed startu demo (dane historyczne). */
    OffsetDateTime ago(long hours) {
        return OffsetDateTime.ofInstant(clock.instant().minusSeconds(hours * 3600), ZONE);
    }

    /** Nowy klucz idempotencji formularza — deterministyczny, różny przy każdym wyświetleniu. */
    String nextFormKey() {
        return new UUID(0x5EED_0000_0000_0000L, ++formCounter).toString();
    }

    void audit(String action, String target, String details) {
        audit.add(new AuditEntry(now(), ACTOR, action, target, details));
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 jest wymagany przez JDK", e);
        }
    }

    /**
     * Powtórzenie operacji z tym samym kluczem: ten sam identyfikator dla tych samych danych, 409 dla innych.
     *
     * @return identyfikator zapamiętany przy pierwszym wywołaniu albo pusty, gdy klucz jest nowy
     */
    Optional<Long> replay(UUID key, Object request) {
        Objects.requireNonNull(key, "idempotencyKey");
        var remembered = idempotency.get(key);
        if (remembered == null) {
            return Optional.empty();
        }
        if (!remembered.request().equals(request)) {
            throw new ConflictException(ConflictException.IDEMPOTENCY_KEY_REUSED,
                    "Klucz idempotencji użyty z innymi danymi");
        }
        return Optional.of(remembered.id());
    }

    void remember(UUID key, Object request, long id) {
        idempotency.put(key, new Remembered(request, id));
    }

    FakeSample sample(long id) {
        var sample = samples.get(id);
        if (sample == null) {
            throw new NotFoundException("Próbka", id);
        }
        return sample;
    }

    FakeRun run(long id) {
        var run = runs.get(id);
        if (run == null) {
            throw new NotFoundException("Uruchomienie", id);
        }
        return run;
    }

    FakeModel model(String version) {
        var model = models.get(version);
        if (model == null) {
            throw new NotFoundException("Model", version);
        }
        return model;
    }

    FakePromotion promotion(long id) {
        var promotion = promotions.get(id);
        if (promotion == null) {
            throw new NotFoundException("Procedura wydania", id);
        }
        return promotion;
    }

    Optional<FakeRun> activeRun() {
        return runs.values().stream().filter(r -> r.status.active()).findFirst();
    }

    Optional<FakePromotion> activePromotion() {
        return promotions.values().stream().filter(p -> !p.status.terminal()).findFirst();
    }

    Optional<FakeModel> champion() {
        return models.values().stream().filter(m -> m.status == ModelStatus.CHAMPION).findFirst();
    }

    int nextLambdaVersion() {
        return models.values().stream().map(m -> m.lambdaVersion).filter(Objects::nonNull)
                .mapToInt(Integer::intValue).max().orElse(0) + 1;
    }

    long validatedHumanSamples() {
        return samples.values().stream().filter(FakeSample::validatedHuman).count();
    }

    /** Ustawia status uruchomienia, z którego pochodzi model, jeśli to uruchomienie jeszcze trwa. */
    void updateRunOf(FakeModel model, RunStatus status) {
        if (model.runId == null) {
            return;
        }
        var run = runs.get(model.runId);
        if (run != null && run.status.active()) {
            run.status = status;
            run.version = bump();
        }
    }

    private record Remembered(Object request, long id) {
    }
}
