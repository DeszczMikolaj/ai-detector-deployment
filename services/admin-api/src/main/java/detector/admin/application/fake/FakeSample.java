package detector.admin.application.fake;

import detector.admin.application.view.CheckResult;
import detector.admin.application.view.LineageRow;
import detector.admin.application.view.Rejection;
import detector.admin.application.view.SampleRow;
import detector.admin.application.view.SampleStatus;
import detector.admin.application.view.SampleType;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/** Próbka w pamięci atrapy (mutowalna, dostęp pod blokadą stanu). */
final class FakeSample {

    final long id;
    final SampleType type;
    final String text;
    final String textHash;
    final OffsetDateTime createdAt;
    String domain;
    String license;
    String sourceRef;
    String note;
    SampleStatus status = SampleStatus.PENDING;
    Integer tokenCount;
    boolean tokenCountExact;
    final List<CheckResult> checks = new ArrayList<>();
    Rejection rejection;
    LineageRow origin;

    FakeSample(long id, SampleType type, String text, OffsetDateTime createdAt) {
        this.id = id;
        this.type = type;
        this.text = text;
        this.textHash = FakeAdminState.sha256(text);
        this.createdAt = createdAt;
        this.tokenCount = text.split("\s+").length;
    }

    boolean validatedHuman() {
        return type == SampleType.HUMAN && status == SampleStatus.VALIDATED;
    }

    SampleRow row() {
        return new SampleRow(id, type, status, checks, domain, license, tokenCount, tokenCountExact, createdAt,
                FakeAdminState.ACTOR);
    }
}
