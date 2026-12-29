package detector.admin.persistence.adminui;

import detector.admin.application.audit.CurrentActor;
import detector.admin.application.port.BulkAction;
import detector.admin.application.port.ConflictException;
import detector.admin.application.port.NewSample;
import detector.admin.application.port.NotFoundException;
import detector.admin.application.port.Pageable;
import detector.admin.application.port.RejectDecision;
import detector.admin.application.port.SampleFilter;
import detector.admin.application.port.SamplePort;
import detector.admin.application.port.Upload;
import detector.admin.application.port.ValidationException;
import detector.admin.application.sample.AdmissionChecks;
import detector.admin.application.sample.AdmissionChecks.TokenRange;
import detector.admin.application.text.NormalizedText;
import detector.admin.application.text.SplitBucket;
import detector.admin.application.view.BulkResult;
import detector.admin.application.view.CheckCode;
import detector.admin.application.view.CheckResult;
import detector.admin.application.view.CheckSource;
import detector.admin.application.view.CheckStatus;
import detector.admin.application.view.ImportReport;
import detector.admin.application.view.LineageRow;
import detector.admin.application.view.PageOf;
import detector.admin.application.view.Rejection;
import detector.admin.application.view.RejectionReason;
import detector.admin.application.view.SampleDetail;
import detector.admin.application.view.SampleRow;
import detector.admin.application.view.SampleStatus;
import detector.admin.application.view.SampleType;
import detector.admin.persistence.core.AcquisitionChannel;
import detector.admin.persistence.core.Sample;
import detector.admin.persistence.core.SampleCheck;
import detector.admin.persistence.core.SampleCheckId;
import detector.admin.persistence.core.SampleCheckRepository;
import detector.admin.persistence.core.SampleLabel;
import detector.admin.persistence.core.SampleRepository;
import detector.admin.persistence.core.SampleText;
import detector.admin.persistence.core.SampleTextRepository;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link SamplePort} na bazie (R03): przepływ 1 z rys. 22 i źródła danych z tab. 30 etapu IV.
 *
 * <p>Przyjęcie próbki to jedna transakcja: {@code sample} (pending), {@code sample_text}, wiersze
 * {@code sample_check} z wstępnej walidacji ({@link AdmissionChecks}, U-05) i wpis w audycie. Duplikat tekstu
 * (ten sam {@code text_sha256}, także próbki odrzuconej albo ze zbioru testowego) nie trafia do bazy. Decyzje
 * administratora blokują wiersz próbki, a zbiorcze — każdą próbkę w osobnej transakcji, żeby jedna nieudana nie
 * cofała pozostałych.
 */
@Component
@Profile("!fake")
public class SampleAdapter implements SamplePort {

    /** Link do próbki w panelu, jak w atrapach P03 (bez prefiksu {@code /admin}). */
    static final String HREF = "/admin/samples/";

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Map<String, String> SORT_COLUMNS = Map.of("createdAt", "s.created_at", "id", "s.id",
            "tokenCount", "s.token_count");
    private static final String ROW_SELECT = """
            SELECT s.id, s.label, s.status, s.domain_code, s.license, s.token_count, s.token_count_exact, s.created_at,
                   s.source_ref, s.note, s.rejection_reason, s.rejection_comment, s.reviewed_at,
                   coalesce(cu.username, 'system') AS created_by_name, coalesce(ru.username, 'system') AS reviewed_by_name
            FROM core.sample s
            LEFT JOIN core.app_user cu ON cu.id = s.created_by
            LEFT JOIN core.app_user ru ON ru.id = s.reviewed_by
            """;

    private final SampleRepository samples;
    private final SampleTextRepository texts;
    private final SampleCheckRepository checks;
    private final AdmissionChecks admission;
    private final AuditWriter audit;
    private final Settings settings;
    private final CurrentActor actor;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    public SampleAdapter(SampleRepository samples, SampleTextRepository texts, SampleCheckRepository checks,
                         AdmissionChecks admission, AuditWriter audit, Settings settings, CurrentActor actor,
                         NamedParameterJdbcTemplate jdbc, TransactionTemplate tx, Clock clock) {
        this.samples = samples;
        this.texts = texts;
        this.checks = checks;
        this.admission = admission;
        this.audit = audit;
        this.settings = settings;
        this.actor = actor;
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    // ---------- przyjęcie ----------

    @Override
    public long add(NewSample sample) {
        return insert(sample, AcquisitionChannel.ADMIN_UPLOAD);
    }

    /** Wstawia próbkę albo zgłasza duplikat ({@code text:DUPLICATE} z linkiem) i nieznaną domenę. */
    long insert(NewSample sample, AcquisitionChannel channel) {
        NormalizedText text = NormalizedText.of(sample.text());
        try {
            Long id = tx.execute(status -> {
                existing(text.sha256()).ifPresent(dup -> {
                    throw duplicate(dup.id());
                });
                checkDomain(sample.domain());
                return create(sample, text, channel);
            });
            return id;
        } catch (DataIntegrityViolationException e) {
            // Wyścig: ten sam tekst wstawiony równolegle między sprawdzeniem a zapisem (sample_text_sha256_key).
            Optional<Duplicate> dup = tx.execute(status -> existing(text.sha256()));
            throw dup.map(d -> duplicate(d.id())).orElseThrow(() -> e);
        }
    }

    private long create(NewSample sample, NormalizedText text, AcquisitionChannel channel) {
        TokenRange range = new TokenRange(settings.integer(Settings.TOKEN_MIN), settings.integer(Settings.TOKEN_MAX));
        AdmissionChecks.Admission result = admission.check(text, sample.license(), range);
        Long actorId = actor.userId().orElse(null);
        long id = samples.nextId();
        Sample entity = new Sample(id, SampleLabel.HUMAN, channel, id, (short) SplitBucket.of(text.sha256()));
        entity.describe(sample.domain(), sample.sourceRef(), sample.license(), sample.note());
        entity.estimateTokens(result.tokenEstimate());
        entity.createdBy(actorId);
        samples.save(entity);
        texts.save(new SampleText(id, text.text(), text.sha256(), text.charCount()));
        for (CheckResult check : result.checks()) {
            checks.save(new SampleCheck(new SampleCheckId(id, persisted(check.code())), persisted(check.status()),
                    persisted(check.source()), check.detail(), check.source() == CheckSource.AUTO ? null : actorId));
        }
        audit.write(AuditWriter.SAMPLE_ADDED, "sample", id, Map.of("text_sha256", text.sha256(),
                "chars", text.charCount(), "channel", channel.name().toLowerCase(Locale.ROOT)));
        samples.flush();
        return id;
    }

    private void checkDomain(String domain) {
        if (domain == null) {
            return;
        }
        List<Boolean> active = jdbc.queryForList("SELECT active FROM core.domain WHERE code = :code",
                Map.of("code", domain), Boolean.class);
        if (active.isEmpty() || !active.getFirst()) {
            throw ValidationException.of("domain", "UNKNOWN");
        }
    }

    /** Istniejąca próbka o tym samym tekście; {@code testSet} — należy do aktualnego zbioru testowego (D5). */
    record Duplicate(long id, boolean testSet) {
    }

    private Optional<Duplicate> existing(String sha256) {
        return jdbc.query("""
                SELECT t.sample_id,
                       EXISTS (SELECT 1 FROM ml.dataset_snapshot_member m
                               JOIN ml.dataset_snapshot d ON d.id = m.snapshot_id
                               WHERE m.sample_id = t.sample_id AND d.purpose = 'test' AND d.retired_at IS NULL) AS test_set
                FROM core.sample_text t WHERE t.text_sha256 = :sha""", Map.of("sha", sha256),
                (rs, i) -> new Duplicate(rs.getLong(1), rs.getBoolean(2))).stream().findFirst();
    }

    private static ValidationException duplicate(long existingId) {
        return ValidationException.withLink("text", "DUPLICATE", HREF + existingId);
    }

    // ---------- import ----------

    @Override
    public ImportReport importFile(Upload file) {
        List<String> records = records(file);
        if (records.size() > Upload.MAX_RECORDS) {
            throw ValidationException.of("file", "TOO_MANY_RECORDS");
        }
        List<Long> created = new ArrayList<>();
        List<ImportReport.ImportIssue> issues = new ArrayList<>();
        for (int i = 0; i < records.size(); i++) {
            int record = i + 1;
            try {
                NewSample sample = parse(records.get(i));
                Optional<Duplicate> dup = tx.execute(s -> existing(NormalizedText.of(sample.text()).sha256()));
                if (dup.isPresent()) {
                    issues.add(new ImportReport.ImportIssue(record, "text",
                            dup.get().testSet() ? "TEST_SET_DUPLICATE" : "EXACT_DUPLICATE", dup.get().id()));
                } else {
                    created.add(insert(sample, AcquisitionChannel.ADMIN_BULK));
                }
            } catch (ValidationException e) {
                var v = e.violations().getFirst();
                issues.add(new ImportReport.ImportIssue(record, issueField(v), v.code(), linkedId(v.href())));
            } catch (JacksonException e) {
                issues.add(new ImportReport.ImportIssue(record, null, "INVALID_RECORD", null));
            }
        }
        tx.executeWithoutResult(s -> audit.write(AuditWriter.SAMPLES_IMPORTED, "file", file.filename(),
                Map.of("records", records.size(), "created", created.size(), "rejected", issues.size())));
        return new ImportReport(file.filename(), records.size(), created, issues);
    }

    /** Rekordy pliku JSON Lines: niepuste wiersze, UTF-8 bez błędów (inaczej {@code file:UNREADABLE}). */
    private static List<String> records(Upload file) {
        byte[] bytes;
        try (InputStream in = file.content().open()) {
            bytes = in.readNBytes((int) Upload.MAX_BYTES + 1);
        } catch (IOException e) {
            throw ValidationException.of("file", "UNREADABLE");
        }
        if (bytes.length > Upload.MAX_BYTES) {
            throw ValidationException.of("file", "TOO_LARGE");
        }
        String content;
        try {
            content = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw ValidationException.of("file", "UNREADABLE");
        }
        if (content.startsWith("﻿")) {
            content = content.substring(1);  // BOM z edytorów w Windows
        }
        return content.lines().filter(line -> !line.isBlank()).toList();
    }

    /** Rekord: obiekt JSON z polami {@code text}, {@code domain}, {@code license}, {@code sourceRef}, {@code note}. */
    private static NewSample parse(String line) {
        JsonNode node = JSON.readTree(line);
        if (!node.isObject()) {
            throw ValidationException.of("record", "INVALID_RECORD");
        }
        return new NewSample(field(node, "text"), field(node, "domain"), field(node, "license"),
                field(node, "sourceRef"), field(node, "note"));
    }

    private static String field(JsonNode node, String name) {
        JsonNode value = node.get(name);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isString()) {
            throw ValidationException.of(name, "INVALID");
        }
        return value.asString();
    }

    /** Pole rekordu z naruszenia; {@code record} oznacza cały rekord, więc pola nie ma. */
    private static String issueField(ValidationException.Violation v) {
        return "record".equals(v.field()) ? null : v.field();
    }

    private static Long linkedId(String href) {
        return href != null && href.startsWith(HREF) ? Long.valueOf(href.substring(HREF.length())) : null;
    }

    // ---------- decyzje ----------

    enum Outcome {
        DONE, NOT_FOUND, NOT_PENDING
    }

    @Override
    public void approve(long id) {
        raise(id, tx.execute(s -> decide(id, null)));
    }

    @Override
    public void reject(long id, RejectDecision decision) {
        raise(id, tx.execute(s -> decide(id, decision)));
    }

    @Override
    public BulkResult bulk(BulkAction action, List<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > BulkAction.MAX_IDS) {
            throw ValidationException.of("ids", "OUT_OF_RANGE");
        }
        RejectDecision decision = action instanceof BulkAction.Reject reject ? reject.decision() : null;
        List<Long> succeeded = new ArrayList<>();
        List<BulkResult.Failure> failed = new ArrayList<>();
        for (long id : new LinkedHashSet<>(ids)) {
            Outcome outcome = tx.execute(s -> decide(id, decision));
            if (outcome == Outcome.DONE) {
                succeeded.add(id);
            } else {
                failed.add(new BulkResult.Failure(id, outcome.name()));
            }
        }
        tx.executeWithoutResult(s -> audit.write(decision == null ? AuditWriter.SAMPLES_BULK_APPROVED
                : AuditWriter.SAMPLES_BULK_REJECTED, "sample", null, Map.of("succeeded", succeeded.size(),
                "failed", failed.size())));
        return new BulkResult(succeeded, failed);
    }

    /** Decyzja administratora w bieżącej transakcji; {@code decision == null} — zatwierdzenie. */
    private Outcome decide(long id, RejectDecision decision) {
        Optional<Sample> found = samples.lockById(id);
        if (found.isEmpty()) {
            return Outcome.NOT_FOUND;
        }
        Sample sample = found.get();
        if (sample.getStatus() != detector.admin.persistence.core.SampleStatus.PENDING) {
            return Outcome.NOT_PENDING;
        }
        Long actorId = actor.userId().orElse(null);
        var now = clock.instant();
        if (decision == null) {
            sample.approve(actorId, now);
        } else {
            sample.reject(detector.admin.persistence.core.RejectionReason.valueOf(decision.reason().name()),
                    decision.comment(), actorId, now);
        }
        var reviewId = new SampleCheckId(id, detector.admin.persistence.core.CheckCode.MANUAL_REVIEW);
        var review = checks.findById(reviewId).orElseGet(() -> new SampleCheck(reviewId,
                detector.admin.persistence.core.CheckStatus.PENDING, detector.admin.persistence.core.CheckSource.MANUAL));
        review.record(decision == null ? detector.admin.persistence.core.CheckStatus.PASSED
                        : detector.admin.persistence.core.CheckStatus.FAILED,
                detector.admin.persistence.core.CheckSource.MANUAL,
                decision == null ? null : decision.reason().name(), actorId, now);
        checks.save(review);
        audit.write(decision == null ? AuditWriter.SAMPLE_APPROVED : AuditWriter.SAMPLE_REJECTED, "sample", id,
                decision == null ? Map.of() : Map.of("reason", decision.reason().name()));
        // Odczyty idą przez JDBC, które nie widzi kontekstu JPA: zapis musi trafić do bazy przed końcem metody.
        samples.flush();
        return Outcome.DONE;
    }

    private static void raise(long id, Outcome outcome) {
        switch (outcome) {
            case NOT_FOUND -> throw new NotFoundException("sample", id);
            case NOT_PENDING -> throw new ConflictException(ConflictException.INVALID_STATE,
                    "Próbka " + id + " nie czeka już na decyzję");
            case DONE -> {
            }
        }
    }

    // ---------- odczyt ----------

    @Override
    public PageOf<SampleRow> page(SampleFilter filter, Pageable pageable) {
        pageable.requireSortIn(SORT_FIELDS);
        MapSqlParameterSource params = new MapSqlParameterSource();
        List<String> where = new ArrayList<>();
        if (filter.status() != null) {
            where.add("s.status = :status");
            params.addValue("status", filter.status().name().toLowerCase(Locale.ROOT));
        }
        if (filter.type() != null) {
            where.add("s.label = :label");
            params.addValue("label", filter.type() == SampleType.HUMAN ? "human" : "ai");
        }
        if (filter.domain() != null) {
            where.add("s.domain_code = :domain");
            params.addValue("domain", filter.domain());
        }
        String condition = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
        String direction = pageable.descending() ? "DESC" : "ASC";
        String order = " ORDER BY " + SORT_COLUMNS.get(pageable.sortField()) + " " + direction + " NULLS LAST, s.id "
                + direction;
        params.addValue("limit", pageable.size()).addValue("offset", pageable.offset());
        List<RowData> rows = jdbc.query(ROW_SELECT + condition + order + " LIMIT :limit OFFSET :offset", params,
                SampleAdapter::rowData);
        long total = jdbc.queryForObject("SELECT count(*) FROM core.sample s" + condition, params, Long.class);
        Map<Long, List<CheckResult>> checksById = checksFor(rows.stream().map(RowData::id).toList());
        return new PageOf<>(rows.stream().map(r -> r.row(checksById.getOrDefault(r.id(), List.of()))).toList(),
                pageable.page(), pageable.size(), total, pageable.sort());
    }

    @Override
    public SampleDetail detail(long id) {
        RowData data = jdbc.query(ROW_SELECT + " WHERE s.id = :id", Map.of("id", id), SampleAdapter::rowData)
                .stream().findFirst().orElseThrow(() -> new NotFoundException("sample", id));
        SampleRow row = data.row(checksFor(List.of(id)).getOrDefault(id, List.of()));
        var text = jdbc.queryForMap("SELECT raw_text, text_sha256 FROM core.sample_text WHERE sample_id = :id",
                Map.of("id", id));
        Optional<Rejection> rejection = data.rejectionReason() == null ? Optional.empty()
                : Optional.of(new Rejection(RejectionReason.valueOf(data.rejectionReason()), data.rejectionComment(),
                        data.reviewedBy(), data.reviewedAt()));
        return new SampleDetail(row, data.sourceRef(), data.note(), (String) text.get("raw_text"),
                ((String) text.get("text_sha256")).strip(), rejection,
                lineage("l.generated_sample_id = :id", "l.source_sample_id", id).stream().findFirst(),
                lineage("l.source_sample_id = :id", "l.generated_sample_id", id));
    }

    private List<LineageRow> lineage(String condition, String otherSampleColumn, long id) {
        return jdbc.query("""
                SELECT %s AS other_id, g.family || ' ' || g.version || coalesce(' ' || g.quantization, '') AS generator,
                       t.mode, t.name || ' v' || t.version AS template, l.generation_params::text AS params
                FROM core.sample_lineage l
                JOIN ml.llm_catalog g ON g.id = l.generator_id
                JOIN ml.prompt_template t ON t.id = l.prompt_template_id
                WHERE %s ORDER BY other_id""".formatted(otherSampleColumn, condition), Map.of("id", id),
                (rs, i) -> new LineageRow(rs.getLong("other_id"), rs.getString("generator"), rs.getString("mode"),
                        rs.getString("template"), params(rs.getString("params"))));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> params(String json) {
        if (json == null) {
            return Map.of();
        }
        Map<String, Object> raw = JSON.readValue(json, Map.class);
        Map<String, Object> out = new HashMap<>();
        raw.forEach((k, v) -> {
            if (v != null) {
                out.put(k, v);
            }
        });
        return out;
    }

    private Map<Long, List<CheckResult>> checksFor(List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<CheckResult>> out = new HashMap<>();
        jdbc.query("SELECT sample_id, check_code, status, source, detail FROM core.sample_check WHERE sample_id IN (:ids)",
                Map.of("ids", ids), rs -> {
                    out.computeIfAbsent(rs.getLong("sample_id"), k -> new ArrayList<>()).add(new CheckResult(
                            CheckCode.valueOf(rs.getString("check_code")),
                            CheckStatus.valueOf(rs.getString("status").toUpperCase(Locale.ROOT)),
                            CheckSource.valueOf(rs.getString("source").toUpperCase(Locale.ROOT)),
                            rs.getString("detail")));
                });
        out.values().forEach(list -> list.sort(Comparator.comparing(CheckResult::code)));
        return out;
    }

    /** Wiersz zapytania o próbkę: pola listy i szczegółów. */
    record RowData(long id, SampleType type, SampleStatus status, String domain, String license, Integer tokenCount,
                   boolean tokenCountExact, OffsetDateTime createdAt, String createdBy, String sourceRef, String note,
                   String rejectionReason, String rejectionComment, String reviewedBy, OffsetDateTime reviewedAt) {

        SampleRow row(List<CheckResult> checks) {
            return new SampleRow(id, type, status, checks, domain, license, tokenCount, tokenCountExact, createdAt,
                    createdBy);
        }
    }

    private static RowData rowData(ResultSet rs, int i) throws SQLException {
        Integer tokens = rs.getObject("token_count", Integer.class);  // null przed szacunkiem (np. import korpusu)
        return new RowData(rs.getLong("id"), "ai".equals(rs.getString("label")) ? SampleType.AI : SampleType.HUMAN,
                SampleStatus.valueOf(rs.getString("status").toUpperCase(Locale.ROOT)), rs.getString("domain_code"),
                rs.getString("license"), tokens, rs.getBoolean("token_count_exact"),
                rs.getObject("created_at", OffsetDateTime.class), rs.getString("created_by_name"),
                rs.getString("source_ref"), rs.getString("note"), rs.getString("rejection_reason"),
                rs.getString("rejection_comment"), rs.getString("reviewed_by_name"),
                rs.getObject("reviewed_at", OffsetDateTime.class));
    }

    // ---------- odwzorowanie wyliczeń widoku na encje ----------

    private static detector.admin.persistence.core.CheckCode persisted(CheckCode code) {
        return detector.admin.persistence.core.CheckCode.valueOf(code.name());
    }

    private static detector.admin.persistence.core.CheckStatus persisted(CheckStatus status) {
        return detector.admin.persistence.core.CheckStatus.valueOf(status.name());
    }

    private static detector.admin.persistence.core.CheckSource persisted(CheckSource source) {
        return detector.admin.persistence.core.CheckSource.valueOf(source.name());
    }
}
