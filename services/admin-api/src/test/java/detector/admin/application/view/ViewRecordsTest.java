package detector.admin.application.view;

import static detector.admin.application.view.ViewFixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Niezmienniki rekordów widoków: kopie kolekcji, wymagane pola, spójność flag końcowych, brak tekstu w toString. */
class ViewRecordsTest {

    @Test
    void collectionsAreDefensivelyCopiedAndUnmodifiable() {
        var checks = new ArrayList<>(List.of(ViewFixtures.check(CheckCode.TOKEN_RANGE, CheckStatus.PASSED)));
        var row = new SampleRow(1, SampleType.HUMAN, SampleStatus.PENDING, checks, null, null, null, false, T0, "admin");

        checks.add(ViewFixtures.check(CheckCode.ENCODING, CheckStatus.FAILED));

        assertThat(row.checks()).hasSize(1);
        assertThatThrownBy(() -> row.checks().add(null)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void lineageParamsAreCopied() {
        var params = new HashMap<String, Object>(ViewFixtures.params());
        var lineage = new LineageRow(5, "bielik-11b", "rewrite", "3", params);

        params.put("top_p", 0.9);

        assertThat(lineage.params()).doesNotContainKey("top_p");
    }

    @Test
    void sampleDetailNeverPrintsText() {
        var detail = new SampleDetail(ViewFixtures.sampleRow(1, SampleStatus.PENDING), "ref", null,
                "Tajny tekst próbki", "a".repeat(64), Optional.empty(), Optional.empty(), List.of());

        assertThat(detail.toString()).doesNotContain("Tajny").contains("id=1").contains("chars=18");
    }

    @Test
    void optionalFieldsMustNotBeNull() {
        assertThatNullPointerException().isThrownBy(() -> new SampleDetail(ViewFixtures.sampleRow(1,
                SampleStatus.PENDING), null, null, "t", "h", null, Optional.empty(), List.of()));
        assertThatNullPointerException().isThrownBy(() -> new OverviewView(1, null,
                new SamplesProgress(0, 1, 0), Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                List.of()));
    }

    @Test
    void overviewFixtureIsValid() {
        var overview = ViewFixtures.overview(3);

        assertThat(overview.version()).isEqualTo(3);
        assertThat(overview.samples().enough()).isTrue();
        assertThat(new SamplesProgress(10, 100, 0).enough()).isFalse();
        assertThat(overview.week()).contains(ViewFixtures.driftWeek());
    }

    @Test
    void driftHistogramHasValueSemanticsAndTenBins() {
        assertThat(ViewFixtures.driftWeek()).isEqualTo(ViewFixtures.driftWeek());
        assertThatThrownBy(() -> new DriftWeek(LocalDate.of(2026, 12, 7), "2", 1, 0, List.of(1L), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @EnumSource(RunStatus.class)
    void runViewTerminalFlagFollowsStatus(RunStatus status) {
        assertThat(ViewFixtures.run(1, status).terminal()).isEqualTo(status.terminal());
        assertThat(status.active()).isNotEqualTo(status.terminal());
        assertThatThrownBy(() -> new RunStatusView(7, 1, status, !status.terminal(), List.of(), null, null, null,
                null, T0, null, Optional.empty())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyFourRunStatusesAreTerminal() {
        assertThat(List.of(RunStatus.values())).filteredOn(RunStatus::terminal)
                .containsExactly(RunStatus.PROMOTED, RunStatus.REJECTED, RunStatus.FAILED, RunStatus.CANCELLED);
    }

    @ParameterizedTest
    @EnumSource(PromotionStatus.class)
    void promotionTerminalFlagFollowsStatus(PromotionStatus status) {
        var finished = status == PromotionStatus.RUNNING ? Optional.<java.time.OffsetDateTime>empty()
                : Optional.of(T0.plusSeconds(40));
        var error = status == PromotionStatus.FAILED ? Optional.of("smoke test failed") : Optional.<String>empty();

        var view = promotion(PromotionKind.PROMOTE, "1", status, status.terminal(), error, finished);

        assertThat(view.terminal()).isEqualTo(status != PromotionStatus.RUNNING);
        assertThatThrownBy(() -> promotion(PromotionKind.PROMOTE, "1", status, !status.terminal(), error, finished))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void promotionFinishedAtPresentExactlyWhenTerminal() {
        assertThatThrownBy(() -> promotion(PromotionKind.PROMOTE, "1", PromotionStatus.RUNNING, false,
                Optional.empty(), Optional.of(T0.plusSeconds(5)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> promotion(PromotionKind.PROMOTE, "1", PromotionStatus.DONE, true,
                Optional.empty(), Optional.empty())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> promotion(PromotionKind.PROMOTE, "1", PromotionStatus.DONE, true,
                Optional.empty(), Optional.of(T0.minusSeconds(1)))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void failedPromotionCarriesError() {
        assertThatThrownBy(() -> promotion(PromotionKind.ROLLBACK, "1", PromotionStatus.FAILED, true,
                Optional.empty(), Optional.of(T0.plusSeconds(5)))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void importHasNoSourceVersionAndOthersDo() {
        assertThat(promotion(PromotionKind.IMPORT, null, PromotionStatus.RUNNING, false, Optional.empty(),
                Optional.empty()).fromVersion()).isNull();
        assertThatThrownBy(() -> promotion(PromotionKind.IMPORT, "1", PromotionStatus.RUNNING, false,
                Optional.empty(), Optional.empty())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> promotion(PromotionKind.PROMOTE, null, PromotionStatus.RUNNING, false,
                Optional.empty(), Optional.empty())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> promotion(PromotionKind.ROLLBACK, "2", PromotionStatus.RUNNING, false,
                Optional.empty(), Optional.empty())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void promotionLambdaVersionIsPositiveWhenKnown() {
        assertThatThrownBy(() -> new PromotionStatusView(1, PromotionKind.PROMOTE, "1", "2", PromotionStatus.RUNNING,
                false, 0, Optional.empty(), T0, Optional.empty())).isInstanceOf(IllegalArgumentException.class);
        assertThat(new PromotionStatusView(1, PromotionKind.PROMOTE, "1", "2", PromotionStatus.DONE, true, 15,
                Optional.empty(), T0, Optional.of(T0.plusSeconds(40))).lambdaVersion()).isEqualTo(15);
    }

    private static PromotionStatusView promotion(PromotionKind kind, String from, PromotionStatus status,
                                                 boolean terminal, Optional<String> error,
                                                 Optional<java.time.OffsetDateTime> finishedAt) {
        return new PromotionStatusView(1, kind, from, "2", status, terminal, null, error, T0, finishedAt);
    }

    @Test
    void modelDetailPromotableOnlyForChallengerWithPassingReport() {
        var challenger = ViewFixtures.model("2", ModelStatus.CHALLENGER);

        assertThat(new ModelDetail(challenger, Optional.of(ViewFixtures.report(true)), true, false).promotable())
                .isTrue();
        assertThatThrownBy(() -> new ModelDetail(challenger, Optional.of(ViewFixtures.report(false)), true, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ModelDetail(challenger, Optional.empty(), true, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ModelDetail(ViewFixtures.model("1", ModelStatus.CHAMPION),
                Optional.of(ViewFixtures.report(true)), true, false)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void modelDetailRollbackOnlyForArchived() {
        assertThat(new ModelDetail(ViewFixtures.model("1", ModelStatus.ARCHIVED), Optional.empty(), false, true)
                .rollbackTarget()).isTrue();
        assertThatThrownBy(() -> new ModelDetail(ViewFixtures.model("3", ModelStatus.REJECTED), Optional.empty(),
                false, true)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void pageOfComputesNavigation() {
        var page = new PageOf<>(List.of("a", "b"), 0, 2, 5, "id");

        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.hasNext()).isTrue();
        assertThat(page.hasPrevious()).isFalse();
        assertThat(new PageOf<>(List.of(), 0, 25, 0, "id").totalPages()).isEqualTo(1);
        assertThat(new PageOf<>(List.of("e"), 2, 2, 5, "id").hasNext()).isFalse();
        assertThatThrownBy(() -> new PageOf<>(List.of(), -1, 2, 0, "id")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PageOf<>(List.of(), 0, 0, 0, "id")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PageOf<>(List.of(), 0, 1, -1, "id")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void importReportAccountsForEveryRecord() {
        var report = new ImportReport("probki.jsonl", 3, List.of(10L, 11L),
                List.of(new ImportReport.ImportIssue(2, "text", "EXACT_DUPLICATE", 4L)));

        assertThat(report.issues()).singleElement().extracting(ImportReport.ImportIssue::existingSampleId)
                .isEqualTo(4L);
        assertThatThrownBy(() -> new ImportReport("x", 5, List.of(1L), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void newRunFormCanStartOnlyWhenAllPreconditionsMet() {
        var met = new Precondition("SAMPLES", "Próbki", true, null);
        var unmet = new Precondition("NO_ACTIVE_RUN", "Brak aktywnego uruchomienia", false, "#7");
        var template = new PromptTemplateOption("rewrite", 3, "rewrite", "Przeredagowanie", "T=0.7");
        var generator = new LlmCatalogEntry(1, "bielik", "11b-v2.3", "Q4_K_M", 6_700_000_000L, "b".repeat(64),
                "Apache-2.0", "abc123", true, 0);

        assertThat(new NewRunForm(List.of(met), List.of(generator), List.of(template), 120, 50, "≈ 40 min",
                "key").canStart()).isTrue();
        assertThat(new NewRunForm(List.of(met, unmet), List.of(), List.of(), 120, 50, null, "key").canStart())
                .isFalse();
    }

    @Test
    void requiredFieldsAreChecked() {
        assertThatNullPointerException().isThrownBy(() -> new ChampionCard(null, T0, 0, 0, null, null, null, null));
        assertThatNullPointerException().isThrownBy(() -> new ActiveRunSummary(1, null, null, null, null, null, null));
        assertThatNullPointerException().isThrownBy(() -> new AlertItem(null, "c", null, null, null));
        assertThatNullPointerException().isThrownBy(() -> new CheckResult(CheckCode.ENCODING, null, CheckSource.AUTO,
                null));
        assertThatNullPointerException().isThrownBy(() -> new Rejection(null, null, null, T0));
        assertThatNullPointerException().isThrownBy(() -> new RunStep(null, null, StepState.DONE, null, null, null,
                null));
        assertThatNullPointerException().isThrownBy(() -> new BatchJobRow("j", null, "spot", BatchState.RUNNING, 1,
                null, null, null, null, null, null, false, null));
        assertThatNullPointerException().isThrownBy(() -> new ModelRow("1", null, null, null, null, null, null, null,
                null, null));
        assertThatNullPointerException().isThrownBy(() -> new SliceComparison(null, "x", 1, 0, 0, 0, true));
        assertThatNullPointerException().isThrownBy(() -> new AuditEntry(T0, null, "a", null, null));
    }

    @Test
    void remainingRecordsAreConstructible() {
        var rejection = new Rejection(RejectionReason.OTHER, "powód", "admin", T0);
        var job = new BatchJobRow("job-1", JobKind.GENERATE, "spot", BatchState.RUNNABLE, 1, 0, 4, T0, null, null,
                null, true, null);
        var bulk = new BulkResult(List.of(1L), List.of(new BulkResult.Failure(2, "NOT_PENDING")));

        assertThat(rejection.reason()).isEqualTo(RejectionReason.OTHER);
        assertThat(job.runnableTooLong()).isTrue();
        assertThat(bulk.failed()).extracting(BulkResult.Failure::code).containsExactly("NOT_PENDING");
        assertThat(ViewFixtures.report(true).gates()).hasSize(1);
    }
}
