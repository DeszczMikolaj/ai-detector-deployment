package detector.admin.web;

import detector.admin.application.port.ModelPort;
import detector.admin.application.port.NotFoundException;
import detector.admin.application.view.EvaluationReport;
import detector.admin.application.view.ModelDetail;
import detector.admin.application.view.ModelRow;
import detector.admin.application.view.ModelStatus;
import detector.admin.application.view.PromotionStatusView;
import detector.admin.application.view.ViewFixtures;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Rejestr modeli do testów widoków: champion v2, challenger v3 z raportem, archiwalny v1 bez raportu. */
public class StubModelPort implements ModelPort {

    static final OffsetDateTime T0 = ViewFixtures.T0;

    public boolean promotable = true;
    public List<String> calls = new ArrayList<>();

    @Override
    public List<ModelRow> list() {
        return List.of(row("v3", ModelStatus.CHALLENGER, null, null, 0.934, 0.041, 9L),
                row("v2", ModelStatus.CHAMPION, T0.minusDays(20), null, 0.927, 0.048, 5L),
                row("v1.1", ModelStatus.REJECTED, null, null, null, null, null),
                row("v1", ModelStatus.ARCHIVED, T0.minusDays(60), T0.minusDays(20), 0.912, 0.061, null));
    }

    @Override
    public ModelDetail detail(String version) {
        calls.add("detail:" + version);
        return switch (version) {
            case "v3" -> new ModelDetail(row("v3", ModelStatus.CHALLENGER, null, null, 0.934, 0.041, 9L),
                    Optional.of(report()), promotable, false);
            case "v1" -> new ModelDetail(row("v1", ModelStatus.ARCHIVED, T0.minusDays(60), T0.minusDays(20), 0.912,
                    0.061, null), Optional.empty(), false, true);
            default -> throw new NotFoundException("model", version);
        };
    }

    private EvaluationReport report() {
        var r = ViewFixtures.report(promotable);
        return new EvaluationReport("v2", "v3", r.testSet(), r.testSetSize(), r.gates(), r.promotable(), r.metrics(),
                r.slices(), r.calibration(), r.confusion(), r.importance(), r.dataset());
    }

    private static ModelRow row(String version, ModelStatus status, OffsetDateTime from, OffsetDateTime to,
                                Double rocAuc, Double fpr, Long runId) {
        return new ModelRow(version, status, T0.minusDays(1), from, to, rocAuc, fpr, "1", "pl_core_news_md-3.8.0",
                runId);
    }

    @Override
    public long promote(String version, String expectedChampion, String confirmVersion, UUID idempotencyKey) {
        throw new UnsupportedOperationException("A3 cz. 2");
    }

    @Override
    public long rollback(String targetVersion, UUID idempotencyKey) {
        throw new UnsupportedOperationException("A3 cz. 2");
    }

    @Override
    public void reject(String version, String reason, UUID idempotencyKey) {
        throw new UnsupportedOperationException("A3 cz. 2");
    }

    @Override
    public PromotionStatusView promotion(long id) {
        throw new UnsupportedOperationException("A3 cz. 2");
    }
}
