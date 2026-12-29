package detector.admin.application.fake;

import detector.admin.application.port.BulkAction;
import detector.admin.application.port.ConflictException;
import detector.admin.application.port.NewSample;
import detector.admin.application.port.Pageable;
import detector.admin.application.port.RejectDecision;
import detector.admin.application.port.SampleFilter;
import detector.admin.application.port.SamplePort;
import detector.admin.application.port.Upload;
import detector.admin.application.port.ValidationException;
import detector.admin.application.view.BulkResult;
import detector.admin.application.view.CheckCode;
import detector.admin.application.view.CheckResult;
import detector.admin.application.view.CheckSource;
import detector.admin.application.view.CheckStatus;
import detector.admin.application.view.ImportReport;
import detector.admin.application.view.LineageRow;
import detector.admin.application.view.PageOf;
import detector.admin.application.view.Rejection;
import detector.admin.application.view.SampleDetail;
import detector.admin.application.view.SampleRow;
import detector.admin.application.view.SampleStatus;
import detector.admin.application.view.SampleType;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Atrapa {@link SamplePort}. Import czyta JSON Lines w UTF-8: jeden obiekt na wiersz z polami {@code text} oraz
 * opcjonalnie {@code domain}, {@code license}, {@code sourceRef}, {@code note}; puste wiersze pomija.
 */
final class FakeSamplePort implements SamplePort {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Set<String> DOMAINS =
            Set.of("publicystyka", "literatura", "nauka", "blog", "forum", "urzedowy");
    private static final Comparator<FakeSample> BY_ID = Comparator.comparingLong(s -> s.id);

    private final FakeAdminState state;

    FakeSamplePort(FakeAdminState state) {
        this.state = state;
    }

    @Override
    public PageOf<SampleRow> page(SampleFilter filter, Pageable pageable) {
        pageable.requireSortIn(SORT_FIELDS);
        synchronized (state) {
            var matching = state.samples.values().stream()
                    .filter(s -> filter.status() == null || s.status == filter.status())
                    .filter(s -> filter.type() == null || s.type == filter.type())
                    .filter(s -> filter.domain() == null || filter.domain().equals(s.domain))
                    .sorted(comparator(pageable))
                    .toList();
            var items = matching.stream().skip(pageable.offset()).limit(pageable.size()).map(FakeSample::row).toList();
            return new PageOf<>(items, pageable.page(), pageable.size(), matching.size(), pageable.sort());
        }
    }

    private static Comparator<FakeSample> comparator(Pageable pageable) {
        Comparator<FakeSample> comparator = switch (pageable.sortField()) {
            case "createdAt" -> Comparator.<FakeSample, java.time.OffsetDateTime>comparing(s -> s.createdAt)
                    .thenComparing(BY_ID);
            case "tokenCount" -> Comparator.<FakeSample, Integer>comparing(s -> s.tokenCount,
                    Comparator.nullsFirst(Comparator.naturalOrder())).thenComparing(BY_ID);
            default -> BY_ID;
        };
        return pageable.descending() ? comparator.reversed() : comparator;
    }

    @Override
    public SampleDetail detail(long id) {
        synchronized (state) {
            var sample = state.sample(id);
            var derived = state.samples.values().stream()
                    .filter(s -> s.origin != null && s.origin.sampleId() == id)
                    .map(s -> new LineageRow(s.id, s.origin.generator(), s.origin.mode(), s.origin.templateVersion(),
                            s.origin.params()))
                    .toList();
            return new SampleDetail(sample.row(), sample.sourceRef, sample.note, sample.text, sample.textHash,
                    Optional.ofNullable(sample.rejection), Optional.ofNullable(sample.origin), derived);
        }
    }

    /** Domena spoza słownika {@code core.domain} (migracja V8) — ta sama odpowiedź co adaptera R03. */
    private static void checkDomain(String domain) {
        if (domain != null && !DOMAINS.contains(domain)) {
            throw ValidationException.of("domain", "UNKNOWN");
        }
    }

    @Override
    public long add(NewSample sample) {
        synchronized (state) {
            var existing = state.sampleByHash.get(FakeAdminState.sha256(sample.text()));
            if (existing != null) {
                throw ValidationException.withLink("text", "DUPLICATE", "/admin/samples/" + existing);
            }
            checkDomain(sample.domain());
            long id = create(sample);
            state.audit("SAMPLE_ADDED", "sample:" + id, null);
            return id;
        }
    }

    private long create(NewSample command) {
        var sample = new FakeSample(state.nextSampleId++, SampleType.HUMAN, command.text(), state.now());
        sample.domain = command.domain();
        sample.license = command.license();
        sample.sourceRef = command.sourceRef();
        sample.note = command.note();
        sample.checks.add(auto(CheckCode.TOKEN_RANGE, CheckStatus.PENDING));
        sample.checks.add(auto(CheckCode.LANGUAGE_PL, CheckStatus.PENDING));
        sample.checks.add(auto(CheckCode.ENCODING, CheckStatus.PASSED));
        sample.checks.add(auto(CheckCode.EXACT_DUPLICATE, CheckStatus.PASSED));
        sample.checks.add(auto(CheckCode.LICENSE_DECLARED,
                command.license() == null ? CheckStatus.WARNING : CheckStatus.PASSED));
        state.samples.put(sample.id, sample);
        state.sampleByHash.put(sample.textHash, sample.id);
        state.bump();
        return sample.id;
    }

    private static CheckResult auto(CheckCode code, CheckStatus status) {
        return new CheckResult(code, status, CheckSource.AUTO, null);
    }

    @Override
    public ImportReport importFile(Upload file) {
        List<String> lines = readLines(file);
        if (lines.size() > Upload.MAX_RECORDS) {
            throw ValidationException.of("file", "TOO_MANY_RECORDS");
        }
        synchronized (state) {
            List<Long> created = new ArrayList<>();
            List<ImportReport.ImportIssue> issues = new ArrayList<>();
            for (int i = 0; i < lines.size(); i++) {
                int record = i + 1;
                try {
                    var sample = parse(lines.get(i));
                    var existing = state.sampleByHash.get(FakeAdminState.sha256(sample.text()));
                    if (existing != null) {
                        issues.add(new ImportReport.ImportIssue(record, "text", "EXACT_DUPLICATE", existing));
                    } else {
                        checkDomain(sample.domain());
                        created.add(create(sample));
                    }
                } catch (ValidationException e) {
                    var v = e.violations().getFirst();
                    issues.add(new ImportReport.ImportIssue(record, "record".equals(v.field()) ? null : v.field(),
                            v.code(), null));
                } catch (JacksonException e) {
                    issues.add(new ImportReport.ImportIssue(record, null, "INVALID_RECORD", null));
                }
            }
            state.audit("SAMPLES_IMPORTED", "file", "przyjęte " + created.size() + ", odrzucone " + issues.size());
            return new ImportReport(file.filename(), lines.size(), created, issues);
        }
    }

    private static NewSample parse(String line) {
        JsonNode node = JSON.readTree(line);
        if (!node.isObject()) {
            throw ValidationException.of("record", "INVALID_RECORD");
        }
        return new NewSample(text(node, "text"), text(node, "domain"), text(node, "license"),
                text(node, "sourceRef"), text(node, "note"));
    }

    private static String text(JsonNode node, String field) {
        var value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isString()) {
            throw ValidationException.of(field, "INVALID");
        }
        return value.asString();
    }

    /** Niepuste wiersze pliku; niepoprawny UTF-8 albo błąd odczytu → {@code file:UNREADABLE}. */
    private static List<String> readLines(Upload file) {
        var decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try (var reader = new BufferedReader(new InputStreamReader(file.content().open(), decoder))) {
            List<String> lines = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    lines.add(line);
                }
                if (lines.size() > Upload.MAX_RECORDS) {
                    break;
                }
            }
            return lines;
        } catch (IOException e) { // także CharacterCodingException (niepoprawny UTF-8)
            throw ValidationException.of("file", "UNREADABLE");
        }
    }

    @Override
    public void approve(long id) {
        synchronized (state) {
            approvePending(requirePending(state.sample(id)));
            state.audit("SAMPLE_APPROVED", "sample:" + id, null);
        }
    }

    @Override
    public void reject(long id, RejectDecision decision) {
        synchronized (state) {
            rejectPending(requirePending(state.sample(id)), decision);
            state.audit("SAMPLE_REJECTED", "sample:" + id, decision.reason().name());
        }
    }

    @Override
    public BulkResult bulk(BulkAction action, List<Long> ids) {
        if (ids.isEmpty() || ids.size() > BulkAction.MAX_IDS) {
            throw ValidationException.of("ids", "OUT_OF_RANGE");
        }
        synchronized (state) {
            List<Long> succeeded = new ArrayList<>();
            List<BulkResult.Failure> failed = new ArrayList<>();
            for (long id : ids) {
                var sample = state.samples.get(id);
                if (sample == null) {
                    failed.add(new BulkResult.Failure(id, "NOT_FOUND"));
                } else if (sample.status != SampleStatus.PENDING) {
                    failed.add(new BulkResult.Failure(id, "NOT_PENDING"));
                } else {
                    switch (action) {
                        case BulkAction.Approve approve -> approvePending(sample);
                        case BulkAction.Reject reject -> rejectPending(sample, reject.decision());
                    }
                    succeeded.add(id);
                }
            }
            state.audit(action instanceof BulkAction.Approve ? "SAMPLES_BULK_APPROVED" : "SAMPLES_BULK_REJECTED",
                    "samples", "zmienione " + succeeded.size() + ", pominięte " + failed.size());
            return new BulkResult(succeeded, failed);
        }
    }

    private static FakeSample requirePending(FakeSample sample) {
        if (sample.status != SampleStatus.PENDING) {
            throw new ConflictException(ConflictException.INVALID_STATE, "Próbka " + sample.id + " nie czeka na decyzję");
        }
        return sample;
    }

    private void approvePending(FakeSample sample) {
        sample.status = SampleStatus.VALIDATED;
        sample.checks.add(new CheckResult(CheckCode.MANUAL_REVIEW, CheckStatus.PASSED, CheckSource.MANUAL, null));
        state.bump();
    }

    private void rejectPending(FakeSample sample, RejectDecision decision) {
        sample.status = SampleStatus.REJECTED;
        sample.rejection = new Rejection(decision.reason(), decision.comment(), FakeAdminState.ACTOR, state.now());
        sample.checks.add(new CheckResult(CheckCode.MANUAL_REVIEW, CheckStatus.FAILED, CheckSource.MANUAL, null));
        state.bump();
    }
}
