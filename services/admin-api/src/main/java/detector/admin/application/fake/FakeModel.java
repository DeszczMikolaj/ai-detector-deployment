package detector.admin.application.fake;

import detector.admin.application.view.EvaluationReport;
import detector.admin.application.view.ModelRow;
import detector.admin.application.view.ModelStatus;
import java.time.OffsetDateTime;

/** Model w rejestrze atrapy. */
final class FakeModel {

    static final String FEATURE_SCHEMA = "1";
    static final String SPACY_MODEL = "pl_core_news_md-3.8.0";

    final String version;
    final OffsetDateTime createdAt;
    final Long runId;
    final EvaluationReport report;
    ModelStatus status;
    OffsetDateTime championFrom;
    OffsetDateTime championTo;
    Integer lambdaVersion;
    Double rocAuc;
    Double fprAtAiMin;
    /** Komunikat błędu testu dymnego przy wydaniu tego modelu; {@code null} — wydanie się udaje. */
    String smokeTestFailure;

    FakeModel(String version, ModelStatus status, OffsetDateTime createdAt, Long runId, EvaluationReport report) {
        this.version = version;
        this.status = status;
        this.createdAt = createdAt;
        this.runId = runId;
        this.report = report;
    }

    boolean rollbackTarget() {
        return status == ModelStatus.ARCHIVED && championFrom != null;
    }

    ModelRow row() {
        return new ModelRow(version, status, createdAt, championFrom, championTo, rocAuc, fprAtAiMin, FEATURE_SCHEMA,
                SPACY_MODEL, runId);
    }
}
