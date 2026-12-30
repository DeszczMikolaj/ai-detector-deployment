package detector.admin.application.port.contract;

import static detector.admin.application.port.contract.ContractAssertions.assertConflict;
import static detector.admin.application.port.contract.ContractAssertions.assertInvalid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.application.port.BulkAction;
import detector.admin.application.port.ConflictException;
import detector.admin.application.port.NewSample;
import detector.admin.application.port.NotFoundException;
import detector.admin.application.port.Pageable;
import detector.admin.application.port.RejectDecision;
import detector.admin.application.port.SampleFilter;
import detector.admin.application.port.SamplePort;
import detector.admin.application.port.Upload;
import detector.admin.application.view.RejectionReason;
import detector.admin.application.view.SampleRow;
import detector.admin.application.view.SampleStatus;
import detector.admin.application.view.SampleType;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Kontrakt {@link SamplePort} wspólny dla atrapy (P03) i realizacji na bazie (R03). Podklasa dostarcza świeży port;
 * testy zakładają tylko to, co same dodały.
 */
public abstract class SamplePortContractTest {

    protected SamplePort port;

    /** Świeży port z niezależnym stanem. */
    protected abstract SamplePort newPort();

    @BeforeEach
    void setUp() {
        port = newPort();
    }

    private static NewSample sample(String text) {
        return new NewSample(text, "publicystyka", "CC-BY-4.0", "test", null);
    }

    private static Upload upload(String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        return new Upload("probki.jsonl", "application/x-ndjson", Math.max(1, bytes.length),
                () -> new ByteArrayInputStream(bytes));
    }

    @Test
    void addedSampleIsPendingHumanAndReadableInDetail() {
        long id = port.add(sample("Kontraktowa próbka numer jeden, napisana przez człowieka."));

        var detail = port.detail(id);
        assertThat(detail.row().id()).isEqualTo(id);
        assertThat(detail.row().type()).isEqualTo(SampleType.HUMAN);
        assertThat(detail.row().status()).isEqualTo(SampleStatus.PENDING);
        assertThat(detail.text()).isEqualTo("Kontraktowa próbka numer jeden, napisana przez człowieka.");
        assertThat(detail.textHash()).matches("[0-9a-f]{64}");
        assertThat(detail.rejection()).isEmpty();
    }

    @Test
    void duplicateTextIsRejectedWithLinkToExistingSample() {
        long id = port.add(sample("Ten sam tekst dwa razy."));

        var violation = assertInvalid(() -> port.add(sample("  Ten sam tekst dwa razy.  ")), "text", "DUPLICATE");
        assertThat(violation.href()).isEqualTo("/admin/samples/" + id);
    }

    @Test
    void unknownSampleIsNotFound() {
        assertThatThrownBy(() -> port.detail(-1)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> port.approve(-1)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> port.reject(-1, RejectDecision.of(RejectionReason.LOOKS_AI)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void approveMovesPendingToValidatedOnlyOnce() {
        long id = port.add(sample("Próbka do zatwierdzenia."));

        port.approve(id);

        assertThat(port.detail(id).row().status()).isEqualTo(SampleStatus.VALIDATED);
        assertConflict(() -> port.approve(id), ConflictException.INVALID_STATE);
        assertConflict(() -> port.reject(id, RejectDecision.of(RejectionReason.LOW_QUALITY)),
                ConflictException.INVALID_STATE);
    }

    @Test
    void rejectStoresReasonAndComment() {
        long id = port.add(sample("Próbka do odrzucenia."));

        port.reject(id, new RejectDecision(RejectionReason.OTHER, "zły format"));

        var detail = port.detail(id);
        assertThat(detail.row().status()).isEqualTo(SampleStatus.REJECTED);
        assertThat(detail.rejection()).hasValueSatisfying(r -> {
            assertThat(r.reason()).isEqualTo(RejectionReason.OTHER);
            assertThat(r.comment()).isEqualTo("zły format");
        });
    }

    @Test
    void pageFiltersByStatusAndSorts() {
        long a = port.add(sample("Pierwsza próbka strony."));
        long b = port.add(sample("Druga próbka strony, trochę dłuższa od pierwszej."));
        port.approve(b);

        var pending = port.page(SampleFilter.byStatus(SampleStatus.PENDING), new Pageable(0, 100, "id,desc"));
        assertThat(pending.items()).extracting(SampleRow::status).containsOnly(SampleStatus.PENDING);
        assertThat(pending.items()).extracting(SampleRow::id).contains(a).doesNotContain(b);
        assertThat(pending.items()).extracting(SampleRow::id).isSortedAccordingTo((x, y) -> Long.compare(y, x));
        assertThat(pending.total()).isEqualTo(pending.items().size());
        assertThat(pending.sort()).isEqualTo("id,desc");
    }

    @Test
    void pageRespectsSizeAndRejectsUnknownSort() {
        port.add(sample("Próbka A."));
        port.add(sample("Próbka B."));

        var first = port.page(SampleFilter.all(), new Pageable(0, 1, "id"));
        assertThat(first.items()).hasSize(1);
        assertThat(first.total()).isGreaterThanOrEqualTo(2);
        assertInvalid(() -> port.page(SampleFilter.all(), Pageable.first("textHash")), "sort", "NOT_ALLOWED");
    }

    @Test
    void bulkReportsPerSampleOutcome() {
        long pending = port.add(sample("Zbiorcza próbka oczekująca."));
        long approved = port.add(sample("Zbiorcza próbka już zatwierdzona."));
        port.approve(approved);

        var result = port.bulk(BulkAction.reject(RejectDecision.of(RejectionReason.NOT_POLISH)),
                List.of(pending, approved, -5L));

        assertThat(result.succeeded()).containsExactly(pending);
        assertThat(result.failed()).extracting(f -> f.id() + ":" + f.code())
                .containsExactlyInAnyOrder(approved + ":NOT_PENDING", "-5:NOT_FOUND");
        assertThat(port.detail(pending).row().status()).isEqualTo(SampleStatus.REJECTED);
    }

    @Test
    void bulkApprovesPendingSamples() {
        long id = port.add(sample("Zbiorcze zatwierdzenie."));

        assertThat(port.bulk(BulkAction.approve(), List.of(id)).succeeded()).containsExactly(id);
        assertThat(port.detail(id).row().status()).isEqualTo(SampleStatus.VALIDATED);
    }

    @Test
    void bulkRequiresOneToHundredIds() {
        assertInvalid(() -> port.bulk(BulkAction.approve(), List.of()), "ids", "OUT_OF_RANGE");
        var tooMany = LongStream.rangeClosed(1, BulkAction.MAX_IDS + 1).boxed().toList();
        assertInvalid(() -> port.bulk(BulkAction.approve(), tooMany), "ids", "OUT_OF_RANGE");
    }

    @Test
    void importAcceptsValidRecordsAndReportsTheRest() {
        long existing = port.add(sample("Tekst, który już jest w bazie."));
        String file = """
                {"text": "Import: pierwsza nowa próbka.", "domain": "blog"}
                {"text": "Tekst, który już jest w bazie."}

                {"text": ""}
                to nie jest JSON
                {"text": "Import: pierwsza nowa próbka."}
                """;

        var report = port.importFile(upload(file));

        assertThat(report.filename()).isEqualTo("probki.jsonl");
        assertThat(report.records()).isEqualTo(5);
        assertThat(report.createdIds()).hasSize(1);
        assertThat(report.issues()).extracting(i -> i.record() + ":" + i.field() + ":" + i.code())
                .containsExactly("2:text:EXACT_DUPLICATE", "3:text:REQUIRED", "4:null:INVALID_RECORD",
                        "5:text:EXACT_DUPLICATE");
        assertThat(report.issues().get(0).existingSampleId()).isEqualTo(existing);
        assertThat(report.issues().get(3).existingSampleId()).isEqualTo(report.createdIds().get(0));
        assertThat(port.detail(report.createdIds().get(0)).row().domain()).isEqualTo("blog");
    }

    @Test
    void importNamesTheFieldOfTheRejectedRecord() {
        var report = port.importFile(upload("""
                {"text": 42}
                {"text": "Rekord z nieznaną domeną.", "domain": "kosmos"}
                {"text": "Rekord ze złym kodem domeny.", "domain": "Zła Domena"}
                ["tablica"]
                """));

        assertThat(report.createdIds()).isEmpty();
        assertThat(report.issues()).extracting(i -> i.record() + ":" + i.field() + ":" + i.code())
                .containsExactly("1:text:INVALID", "2:domain:UNKNOWN", "3:domain:INVALID", "4:null:INVALID_RECORD");
        assertInvalid(() -> port.add(new NewSample("Próbka z nieznaną domeną.", "kosmos", null, null, null)),
                "domain", "UNKNOWN");
    }

    /** PostgreSQL nie przechowuje U+0000: taki rekord jest odrzucany, a pozostałe wchodzą do bazy. */
    @Test
    void recordWithANulCharacterDoesNotStopTheImport() {
        var report = port.importFile(upload("""
                {"text": "Rekord przed uszkodzonym."}
                {"text": "Tekst ze znakiem \\u0000 w środku."}
                {"text": "Rekord z uszkodzoną notatką.", "note": "a\\u0000b"}
                {"text": "Rekord po uszkodzonych."}
                """));

        assertThat(report.createdIds()).hasSize(2);
        assertThat(report.issues()).extracting(i -> i.record() + ":" + i.field() + ":" + i.code())
                .containsExactly("2:text:ENCODING", "3:note:ENCODING");
        assertInvalid(() -> port.add(new NewSample("Tekst \0 z formularza.", null, null, null, null)),
                "text", "ENCODING");
    }

    @Test
    void importRejectsTooManyRecordsAndUnreadableFiles() {
        String many = "{\"text\": \"x\"}\n".repeat(Upload.MAX_RECORDS + 1);
        assertInvalid(() -> port.importFile(upload(many)), "file", "TOO_MANY_RECORDS");

        var broken = new Upload("zepsuty.jsonl", null, 10, () -> {
            throw new IOException("dysk");
        });
        assertInvalid(() -> port.importFile(broken), "file", "UNREADABLE");

        byte[] latin2 = {(byte) 0xB1, (byte) 0xE6, '\n'};
        assertInvalid(() -> port.importFile(new Upload("latin2.txt", null, 3, () -> new ByteArrayInputStream(latin2))),
                "file", "UNREADABLE");
    }
}
