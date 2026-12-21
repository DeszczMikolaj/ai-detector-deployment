package detector.admin.application.port;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.application.view.RejectionReason;
import detector.admin.application.view.SampleStatus;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Walidacja poleceń i filtrów portów admin-ui: błędy jako {@link ValidationException} (422) z polem i kodem. */
class CommandsTest {

    private static final Upload.Content EMPTY = () -> new ByteArrayInputStream(new byte[0]);

    static void assertViolation(ThrowingCallable call, String field, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ValidationException.class, e -> {
            assertThat(e.violations()).extracting(ValidationException.Violation::field).contains(field);
            assertThat(e.violations()).filteredOn(v -> v.field().equals(field))
                    .extracting(ValidationException.Violation::code).contains(code);
        });
    }

    @Test
    void pageableParsesSort() {
        var pageable = new Pageable(2, 10, "createdAt,desc");

        assertThat(pageable.sortField()).isEqualTo("createdAt");
        assertThat(pageable.descending()).isTrue();
        assertThat(pageable.offset()).isEqualTo(20);
        assertThat(Pageable.first("id").descending()).isFalse();
        assertThat(Pageable.first("id").size()).isEqualTo(Pageable.DEFAULT_SIZE);
        assertThat(pageable.requireSortIn(Set.of("createdAt"))).isSameAs(pageable);
    }

    @ParameterizedTest
    @CsvSource({"-1, 10, id, page", "0, 0, id, size", "0, 101, id, size", "0, 10, 'id;drop', sort",
            "0, 10, 'id,sideways', sort"})
    void pageableRejectsOutOfRangeValues(int page, int size, String sort, String field) {
        assertThatThrownBy(() -> new Pageable(page, size, sort)).isInstanceOfSatisfying(ValidationException.class,
                e -> assertThat(e.violations()).extracting(ValidationException.Violation::field).containsExactly(field));
    }

    @Test
    void pageableRejectsSortOutsideWhitelist() {
        assertViolation(() -> Pageable.first("textHash").requireSortIn(SamplePort.SORT_FIELDS), "sort", "NOT_ALLOWED");
        assertViolation(() -> Pageable.first("actor").requireSortIn(AuditPort.SORT_FIELDS), "sort", "NOT_ALLOWED");
        assertThat(Pageable.first("at").requireSortIn(AuditPort.SORT_FIELDS).sortField()).isEqualTo("at");
    }

    @Test
    void newSampleNormalisesAndValidates() {
        var sample = new NewSample("  Tekst próbki.\n", " publicystyka ", " ", null, "notatka");

        assertThat(sample.text()).isEqualTo("Tekst próbki.");
        assertThat(sample.domain()).isEqualTo("publicystyka");
        assertThat(sample.license()).isNull();
        assertThat(sample.toString()).doesNotContain("Tekst").contains("chars=13");

        assertViolation(() -> new NewSample("   ", null, null, null, null), "text", "REQUIRED");
        assertViolation(() -> new NewSample(null, null, null, null, null), "text", "REQUIRED");
        assertViolation(() -> new NewSample("a".repeat(NewSample.MAX_TEXT_CHARS + 1), null, null, null, null),
                "text", "TOO_LONG");
        assertViolation(() -> new NewSample("ok", "Prasa!", null, null, null), "domain", "INVALID");
        assertViolation(() -> new NewSample("ok", null, "x".repeat(501), null, null), "license", "TOO_LONG");
    }

    @Test
    void newSampleNormalisesTextWithTheSharedRule() {
        // Reguła v1 zamiast String.strip(): NFC, LF, obcięcie U+00A0 i U+FEFF, ale nie U+001F (normalization.v1.md).
        assertThat(new NewSample("\ufeff\u00a0Zaz\u0307o\u0301\u0142c\u0301\r\n", null, null, null, null).text())
                .isEqualTo("Zażółć");
        assertThat(new NewSample("\u001fTekst", null, null, null, null).text()).isEqualTo("\u001fTekst");
        assertViolation(() -> new NewSample("Tekst \ud800 zepsuty", null, null, null, null), "text", "ENCODING");
        assertViolation(() -> new NewSample("\u3000\ufeff", null, null, null, null), "text", "REQUIRED");
    }

    @Test
    void newSampleCountsCodePointsNotUtf16Units() {
        String emoji = "😀"; // jeden punkt kodowy, dwie jednostki UTF-16
        assertThat(new NewSample(emoji.repeat(NewSample.MAX_TEXT_CHARS), null, null, null, null).text())
                .hasSize(2 * NewSample.MAX_TEXT_CHARS);
    }

    @Test
    void newSampleReportsAllViolationsAtOnce() {
        assertThatThrownBy(() -> new NewSample("", "ZŁA", null, "s".repeat(501), "n".repeat(501)))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.violations())
                        .extracting(ValidationException.Violation::field)
                        .containsExactly("text", "domain", "sourceRef", "note"));
    }

    @Test
    void uploadEnforcesSizeLimit() {
        assertThat(new Upload("p.jsonl", "application/x-ndjson", Upload.MAX_BYTES, EMPTY).sizeBytes())
                .isEqualTo(5_242_880);
        assertViolation(() -> new Upload("p.jsonl", null, Upload.MAX_BYTES + 1, EMPTY), "file", "TOO_LARGE");
        assertViolation(() -> new Upload("p.jsonl", null, 0, EMPTY), "file", "EMPTY");
        assertViolation(() -> new Upload(" ", null, 10, EMPTY), "file", "REQUIRED");
        assertThatNullPointerException().isThrownBy(() -> new Upload("p.jsonl", null, 10, null));
    }

    @Test
    void rejectDecisionRequiresCommentForOther() {
        assertThat(RejectDecision.of(RejectionReason.DUPLICATE).comment()).isNull();
        assertThat(new RejectDecision(RejectionReason.OTHER, " nieczytelny skan ").comment())
                .isEqualTo("nieczytelny skan");
        assertViolation(() -> new RejectDecision(RejectionReason.OTHER, "  "), "comment", "REQUIRED");
        assertViolation(() -> new RejectDecision(null, "x"), "reason", "REQUIRED");
        assertViolation(() -> new RejectDecision(RejectionReason.LOOKS_AI, "c".repeat(501)), "comment", "TOO_LONG");
    }

    @Test
    void bulkActionsCarryTheirData() {
        var reject = BulkAction.reject(RejectDecision.of(RejectionReason.NOT_POLISH));

        assertThat(BulkAction.approve()).isSameAs(BulkAction.Approve.INSTANCE);
        assertThat(reject).isInstanceOfSatisfying(BulkAction.Reject.class,
                r -> assertThat(r.decision().reason()).isEqualTo(RejectionReason.NOT_POLISH));
        assertThatNullPointerException().isThrownBy(() -> new BulkAction.Reject(null));
    }

    @Test
    void startRunValidatesFields() {
        assertThat(new StartRun(1, "rewrite", 3, JobQueue.SPOT).queue()).isEqualTo(JobQueue.SPOT);
        assertViolation(() -> new StartRun(1, " ", 3, JobQueue.SPOT), "templateId", "REQUIRED");
        assertViolation(() -> new StartRun(1, "rewrite", 0, JobQueue.SPOT), "templateVersion", "OUT_OF_RANGE");
        assertViolation(() -> new StartRun(1, "rewrite", 1, null), "queue", "REQUIRED");
    }

    @Test
    void filtersTreatBlankAsAbsent() {
        assertThat(new SampleFilter(null, null, "  ").domain()).isNull();
        assertThat(SampleFilter.all()).isEqualTo(new SampleFilter(null, null, null));
        assertThat(SampleFilter.byStatus(SampleStatus.PENDING).status()).isEqualTo(SampleStatus.PENDING);
        assertThat(JobFilter.ofRun(7).runId()).isEqualTo(7L);
        assertThat(JobFilter.all().runId()).isNull();
        assertThat(new AuditFilter(" ", " SAMPLE_APPROVED ", null, null).action()).isEqualTo("SAMPLE_APPROVED");
        assertThat(AuditFilter.all().actor()).isNull();
    }

    @Test
    void auditFilterRejectsReversedRange() {
        var day = LocalDate.of(2026, 12, 14);
        assertThat(new AuditFilter(null, null, day, day).from()).isEqualTo(day);
        assertViolation(() -> new AuditFilter(null, null, day, day.minusDays(1)), "to", "BEFORE_FROM");
    }

    @Test
    void exceptionsExposeCodesWithoutValues() {
        var validation = ValidationException.withLink("text", "DUPLICATE", "/samples/4");
        var conflict = new ConflictException(ConflictException.RUN_ACTIVE, "Trwa uruchomienie 7");

        assertThat(validation.getMessage()).isEqualTo("text:DUPLICATE");
        assertThat(validation.violations()).singleElement()
                .extracting(ValidationException.Violation::href).isEqualTo("/samples/4");
        assertThat(conflict.code()).isEqualTo("RUN_ACTIVE");
        assertThat(new NotFoundException("Próbka", 9).getMessage()).isEqualTo("Próbka 9 nie istnieje");
        assertThatIllegalArgumentException().isThrownBy(() -> new ValidationException(List.of()));
        assertThatNullPointerException().isThrownBy(() -> new ConflictException(null, "x"));
        assertThatNullPointerException().isThrownBy(() -> new ValidationException.Violation(null, "c", null));
    }
}
