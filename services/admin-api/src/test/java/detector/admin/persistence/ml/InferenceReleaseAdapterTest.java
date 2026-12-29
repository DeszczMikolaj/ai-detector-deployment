package detector.admin.persistence.ml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.port.ConflictException;
import detector.admin.application.view.InferenceReleaseRow;
import detector.admin.application.view.ReleaseKind;
import detector.admin.application.view.ReleaseStatus;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(PostgresContainerConfiguration.class)
@Transactional
class InferenceReleaseAdapterTest {

    @Autowired InferenceReleaseAdapter adapter;
    @Autowired NamedParameterJdbcTemplate jdbc;

    @Test
    void successfulReleaseRecordsAliasChangeAndAudit() {
        long id = adapter.start(ReleaseKind.CODE, "def5678");
        assertThat(adapter.running()).contains("wydanie usługi oceny #" + id + " (code)");

        adapter.succeed(id, "8", "9");

        InferenceReleaseRow row = adapter.recent(5).getFirst();
        assertThat(row).extracting(InferenceReleaseRow::id, InferenceReleaseRow::kind, InferenceReleaseRow::imageTag,
                        InferenceReleaseRow::status, InferenceReleaseRow::fromVersion, InferenceReleaseRow::toVersion,
                        InferenceReleaseRow::actor)
                .containsExactly(id, ReleaseKind.CODE, "def5678", ReleaseStatus.SUCCEEDED, "8", "9", "system");
        assertThat(row.finishedAt()).isNotNull();
        assertThat(adapter.running()).isEmpty();
        assertThat(audit(id)).containsExactly(
                Map.of("action", InferenceReleaseAdapter.RELEASE_STARTED,
                        "details", "{\"kind\": \"code\", \"image_tag\": \"def5678\"}"),
                Map.of("action", InferenceReleaseAdapter.RELEASE_SUCCEEDED,
                        "details", "{\"kind\": \"code\", \"image_tag\": \"def5678\", \"to_version\": \"9\", "
                                + "\"from_version\": \"8\"}"));
    }

    @Test
    void failedAndAbandonedReleasesKeepTheReason() {
        long failed = adapter.start(ReleaseKind.CONFIG, null);
        adapter.fail(failed, "x".repeat(InferenceReleaseAdapter.MAX_ERROR + 50));
        long interrupted = adapter.start(ReleaseKind.CONFIG, null);

        assertThat(adapter.abandonRunning("restart")).isEqualTo(1);

        List<InferenceReleaseRow> rows = adapter.recent(5);
        assertThat(rows).extracting(InferenceReleaseRow::id).containsExactly(interrupted, failed);
        assertThat(rows).extracting(InferenceReleaseRow::status).containsOnly(ReleaseStatus.FAILED);
        assertThat(rows.getFirst().error()).isEqualTo("restart");
        assertThat(rows.get(1).error()).hasSize(InferenceReleaseAdapter.MAX_ERROR);
        assertThat(rows.get(1).toVersion()).isNull();
        assertThat(audit(interrupted)).extracting(m -> m.get("action"))
                .containsExactly(InferenceReleaseAdapter.RELEASE_STARTED, InferenceReleaseAdapter.RELEASE_FAILED);
        assertThat(InferenceReleaseAdapter.truncate(" ")).isEqualTo("brak opisu błędu");
    }

    /** Ostatni w teście: naruszenie unikalnego indeksu przerywa transakcję testu. */
    @Test
    void onlyOneReleaseRunsAtATime() {
        adapter.start(ReleaseKind.CODE, "def5678");

        assertThatThrownBy(() -> adapter.start(ReleaseKind.CONFIG, null))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.code()).isEqualTo(ConflictException.INVALID_STATE));
    }

    private List<Map<String, Object>> audit(long id) {
        return jdbc.queryForList("""
                SELECT action, details::text AS details FROM core.audit_log
                WHERE target_type = 'inference_release' AND target_id = :id ORDER BY id""",
                Map.of("id", String.valueOf(id)));
    }
}
