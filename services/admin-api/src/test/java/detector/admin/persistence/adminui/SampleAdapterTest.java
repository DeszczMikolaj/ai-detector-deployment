package detector.admin.persistence.adminui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.port.AuditFilter;
import detector.admin.application.port.NewSample;
import detector.admin.application.port.Pageable;
import detector.admin.application.port.RejectDecision;
import detector.admin.application.port.SampleFilter;
import detector.admin.application.port.Upload;
import detector.admin.application.port.ValidationException;
import detector.admin.application.text.NormalizedText;
import detector.admin.application.text.SplitBucket;
import detector.admin.application.view.CheckCode;
import detector.admin.application.view.CheckResult;
import detector.admin.application.view.CheckSource;
import detector.admin.application.view.CheckStatus;
import detector.admin.application.view.RejectionReason;
import detector.admin.application.view.SampleType;
import detector.admin.persistence.DbFixtures;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Zachowanie {@link SampleAdapter} i {@link AuditAdapter} poza kontraktem portu: co trafia do bazy. */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
@Transactional
class SampleAdapterTest {

    private static final String TEXT = "Rada gminy przyjęła wczoraj uchwałę w sprawie budowy nowej szkoły podstawowej.";

    @Autowired SampleAdapter adapter;
    @Autowired AuditAdapter audit;
    @Autowired JdbcTemplate jdbc;
    DbFixtures db;

    @BeforeEach
    void setUp() {
        db = new DbFixtures(jdbc);
    }

    private static Upload upload(String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        return new Upload("probki.jsonl", "application/x-ndjson", bytes.length, () -> new ByteArrayInputStream(bytes));
    }

    @Test
    void admissionStoresNormalizedTextBucketEstimateAndChecks() {
        long id = adapter.add(new NewSample("﻿ " + TEXT + "\r\n", "publicystyka", "CC-BY-4.0", "gazeta", "notatka"));

        NormalizedText expected = NormalizedText.of(TEXT);
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT s.label, s.status, s.acquisition_channel, s.group_id, s.split_bucket, s.token_count,
                       s.token_count_exact, s.created_by, t.raw_text, t.text_sha256, t.char_count
                FROM core.sample s JOIN core.sample_text t ON t.sample_id = s.id WHERE s.id = ?""", id);
        assertThat(row).containsEntry("label", "human").containsEntry("status", "pending")
                .containsEntry("acquisition_channel", "admin_upload").containsEntry("group_id", id)
                .containsEntry("split_bucket", SplitBucket.of(expected.sha256()))
                .containsEntry("token_count", 12).containsEntry("token_count_exact", false)
                .containsEntry("raw_text", TEXT).containsEntry("text_sha256", expected.sha256())
                .containsEntry("char_count", expected.charCount());
        assertThat(row.get("created_by")).isNull();

        var checks = adapter.detail(id).row().checks();
        assertThat(checks).extracting(CheckResult::code).containsExactly(CheckCode.values());
        assertThat(checks).filteredOn(c -> c.code() == CheckCode.TOKEN_RANGE).singleElement()
                .satisfies(c -> assertThat(c.status()).isEqualTo(CheckStatus.FAILED));  // 12 tokenów
        assertThat(checks).filteredOn(c -> c.code() == CheckCode.LANGUAGE_PL).singleElement()
                .satisfies(c -> assertThat(c.status()).isEqualTo(CheckStatus.PASSED));
        assertThat(checks).filteredOn(c -> c.code() == CheckCode.MANUAL_REVIEW).singleElement()
                .satisfies(c -> assertThat(c.status()).isEqualTo(CheckStatus.PENDING));
    }

    @Test
    void admissionIsAuditedWithoutText() {
        long id = adapter.add(new NewSample(TEXT, null, null, null, null));

        var entry = audit.audit(new AuditFilter(null, AuditWriter.SAMPLE_ADDED, null, null), Pageable.first("at,desc"))
                .items().getFirst();
        assertThat(entry.target()).isEqualTo("sample:" + id);
        assertThat(entry.actor()).isEqualTo("system");
        assertThat(entry.details()).contains(NormalizedText.of(TEXT).sha256()).doesNotContain("Rada gminy");
    }

    @Test
    void unknownOrInactiveDomainIsRejected() {
        jdbc.update("UPDATE core.domain SET active = false WHERE code = 'forum'");
        for (String domain : new String[] {"nieistniejaca", "forum"}) {
            assertThatThrownBy(() -> adapter.add(new NewSample(TEXT, domain, null, null, null)))
                    .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.violations())
                            .anySatisfy(v -> assertThat(v.field() + ":" + v.code()).isEqualTo("domain:UNKNOWN")));
        }
    }

    @Test
    void decisionsRecordReviewerTimeAndManualReview() {
        long approved = adapter.add(new NewSample(TEXT, null, null, null, null));
        long rejected = adapter.add(new NewSample(TEXT + " Druga.", null, null, null, null));

        adapter.approve(approved);
        adapter.reject(rejected, new RejectDecision(RejectionReason.LOOKS_AI, "styl modelu"));

        assertThat(jdbc.queryForObject("SELECT reviewed_at IS NOT NULL FROM core.sample WHERE id = ?", Boolean.class,
                approved)).isTrue();
        var review = adapter.detail(rejected).row().checks().stream()
                .filter(c -> c.code() == CheckCode.MANUAL_REVIEW).findFirst().orElseThrow();
        assertThat(review).isEqualTo(new CheckResult(CheckCode.MANUAL_REVIEW, CheckStatus.FAILED, CheckSource.MANUAL,
                "LOOKS_AI"));
        assertThat(adapter.detail(rejected).rejection()).hasValueSatisfying(r -> {
            assertThat(r.comment()).isEqualTo("styl modelu");
            assertThat(r.by()).isEqualTo("system");
        });
        assertThat(audit.audit(new AuditFilter("system", AuditWriter.SAMPLE_REJECTED, null, null),
                Pageable.first("at")).items()).singleElement()
                .satisfies(e -> assertThat(e.details()).contains("LOOKS_AI"));
    }

    @Test
    void seedSampleWithoutReviewRowGetsOneOnDecision() {
        long id = db.humanSample();
        jdbc.update("UPDATE core.sample SET status = 'pending' WHERE id = ?", id);
        db.sampleText(id, "Próbka z importu korpusu bez wierszy kontroli.");

        adapter.approve(id);

        assertThat(adapter.detail(id).row().checks()).singleElement()
                .satisfies(c -> assertThat(c.status()).isEqualTo(CheckStatus.PASSED));
    }

    @Test
    void importMarksTestSetDuplicatesAndHandlesBomAndFieldTypes() {
        long testSample = db.humanSample();
        String testText = "Tekst ze zbioru testowego.";
        db.sampleText(testSample, testText);
        long snapshot = db.testSnapshot("test-2026-11", true, false);
        jdbc.update("""
                INSERT INTO ml.dataset_snapshot_member (snapshot_id, sample_id, split)
                VALUES (?, ?, 'test')""", snapshot, testSample);

        var report = adapter.importFile(upload("﻿{\"text\": \"" + testText + "\"}\n"
                + "{\"text\": \"Nowy tekst z pliku.\", \"sourceRef\": \"https://example.org\", \"note\": \"n\"}\n"
                + "{\"text\": 42}\n"
                + "[\"tablica\"]\n"
                + "{\"text\": \"Tekst z nieznaną domeną.\", \"domain\": \"kosmos\"}\n"));

        assertThat(report.issues()).extracting(i -> i.record() + ":" + i.field() + ":" + i.code())
                .containsExactly("1:text:TEST_SET_DUPLICATE", "3:text:INVALID", "4:null:INVALID_RECORD",
                        "5:domain:UNKNOWN");
        assertThat(report.issues().getFirst().existingSampleId()).isEqualTo(testSample);
        var created = adapter.detail(report.createdIds().getFirst());
        assertThat(created.sourceRef()).isEqualTo("https://example.org");
        assertThat(jdbc.queryForObject("SELECT acquisition_channel FROM core.sample WHERE id = ?", String.class,
                report.createdIds().getFirst())).isEqualTo("admin_bulk");
        assertThat(audit.audit(new AuditFilter(null, AuditWriter.SAMPLES_IMPORTED, null, null), Pageable.first("at"))
                .items()).singleElement().satisfies(e -> {
                    assertThat(e.target()).isEqualTo("file:probki.jsonl");
                    assertThat(e.details()).contains("\"created\": 1");
                });
    }

    @Test
    void pageFiltersByTypeAndDomainAndSortsByTokenCount() {
        long shortOne = adapter.add(new NewSample("Krótki tekst.", "blog", null, null, null));
        long longOne = adapter.add(new NewSample(TEXT, "blog", null, null, null));
        long ai = db.aiSample(db.humanSample());

        var page = adapter.page(new SampleFilter(null, SampleType.HUMAN, "blog"), new Pageable(0, 10, "tokenCount,desc"));

        assertThat(page.items()).extracting(r -> r.id()).containsExactly(longOne, shortOne);
        assertThat(adapter.page(new SampleFilter(null, SampleType.AI, null), Pageable.first("id")).items())
                .extracting(r -> r.id()).contains(ai);
    }

    @Test
    void detailShowsLineageInBothDirections() {
        long human = db.humanSample();
        db.sampleText(human, "Próbka ludzka, z której powstał tekst AI.");
        long ai = db.aiSample(human);
        db.sampleText(ai, "Tekst AI wygenerowany z próbki ludzkiej.");
        short generator = db.generator();
        long template = db.template();
        jdbc.update("""
                INSERT INTO core.sample_lineage (generated_sample_id, source_sample_id, generator_id, prompt_template_id,
                                                 seed, attempts, generation_params)
                VALUES (?, ?, ?, ?, 7, 1, '{"temperature": 0.7, "top_p": null}')""", ai, human, generator, template);

        var origin = adapter.detail(ai).origin().orElseThrow();
        assertThat(origin.sampleId()).isEqualTo(human);
        assertThat(origin.generator()).startsWith("bielik ").endsWith(" Q4_K_M");
        assertThat(origin.mode()).isEqualTo("continuation");
        assertThat(origin.templateVersion()).endsWith(" v1");
        assertThat(origin.params()).containsEntry("temperature", 0.7).doesNotContainKey("top_p");
        assertThat(adapter.detail(human).derived()).extracting(r -> r.sampleId()).containsExactly(ai);
    }

    @Test
    void auditFiltersByDateRangeAndActor() {
        adapter.add(new NewSample(TEXT, null, null, null, null));
        LocalDate today = LocalDate.now(AuditAdapter.ZONE);

        assertThat(audit.audit(new AuditFilter(null, null, today, today), Pageable.first("at")).items()).isNotEmpty();
        assertThat(audit.audit(new AuditFilter("ktos-inny", null, null, null), Pageable.first("at")).items()).isEmpty();
    }
}
