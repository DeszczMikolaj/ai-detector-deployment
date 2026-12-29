package detector.admin.persistence.adminui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.model.PromotionRequested;
import detector.admin.application.port.ConflictException;
import detector.admin.application.view.ModelRow;
import detector.admin.application.view.ModelStatus;
import detector.admin.application.view.PromotionKind;
import detector.admin.application.view.PromotionStatus;
import detector.admin.application.view.SliceType;
import detector.admin.security.AdminUserDetailsService;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/** Mapowanie rejestru i raportu z bazy oraz zapis poleceń (procedura RUNNING, audyt, zdarzenie dla R08). */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
@Transactional
@RecordApplicationEvents
class ModelAdapterTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ModelAdapter adapter;

    @Autowired
    ApplicationEvents events;

    @Autowired
    AdminUserDetailsService users;

    @Test
    void registerIsNewestFirstWithChampionPeriodsAndMetrics() {
        new ModelSeed(jdbc, true);

        var rows = adapter.list();

        assertThat(rows).extracting(ModelRow::version).containsExactly("v3", "v2", "v1");
        var v2 = rows.get(1);
        assertThat(v2.status()).isEqualTo(ModelStatus.CHAMPION);
        assertThat(v2.championFrom()).isEqualTo(at(ModelSeed.PROMOTED));
        assertThat(v2.championTo()).isNull();
        var v1 = rows.get(2);
        assertThat(v1.championFrom()).isEqualTo(at(ModelSeed.IMPORTED));
        assertThat(v1.championTo()).as("do promocji v2").isEqualTo(at(ModelSeed.PROMOTED));
        var v3 = rows.getFirst();
        assertThat(v3.rocAuc()).isEqualTo(0.934);
        assertThat(v3.fprAtAiMin()).isEqualTo(0.041);
        assertThat(v3.featureSchemaVersion()).isEqualTo("2");
        assertThat(v1.rocAuc()).as("v1 bez raportu").isNull();
    }

    @Test
    void reportComesFromGatesMetricsAndSnapshots() {
        new ModelSeed(jdbc, true);

        var detail = adapter.detail("v3");

        assertThat(detail.promotable()).isTrue();
        assertThat(detail.rollbackTarget()).isFalse();
        var report = detail.evaluation().orElseThrow();
        assertThat(report.championVersion()).isEqualTo("v2");
        assertThat(report.testSet()).isEqualTo("test-2026-11");
        assertThat(report.testSetSize()).isEqualTo(3576);
        assertThat(report.gates()).extracting(g -> g.code() + ":" + g.passed()).containsExactly("G1:true", "G4:true");
        assertThat(report.gates().getFirst().ciLow()).isEqualTo(0.001);
        assertThat(report.gates().get(1).delta()).isNull();
        assertThat(report.metrics()).extracting(m -> m.metric()).containsExactlyInAnyOrder("roc_auc", "fpr_at_ai_min");
        var roc = report.metrics().stream().filter(m -> m.metric().equals("roc_auc")).findFirst().orElseThrow();
        assertThat(roc.delta()).isCloseTo(0.007, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(roc.ciHigh()).isEqualTo(0.013);
        assertThat(report.slices()).singleElement().satisfies(s -> {
            assertThat(s.type()).isEqualTo(SliceType.DOMAIN);
            assertThat(s.value()).isEqualTo("blog");
            assertThat(s.passed()).as("wynik bramki G4").isTrue();
        });
        assertThat(report.calibration().eceChallenger()).isEqualTo(0.027);
        assertThat(report.calibration().eceChampion()).isNaN();
        assertThat(report.dataset().samplesHuman()).isEqualTo(620);
        assertThat(report.dataset().manifestUri()).endsWith("/manifest.json");
        assertThat(adapter.detail("v1").evaluation()).isEmpty();
        assertThat(adapter.detail("v1").rollbackTarget()).isTrue();
    }

    @Test
    void failedGateMakesTheChallengerNotPromotable() {
        new ModelSeed(jdbc, false);

        assertThat(adapter.detail("v3").promotable()).isFalse();
        assertThatThrownBy(() -> adapter.promote("v3", "v2", "v3", UUID.randomUUID()))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.code()).isEqualTo(ConflictException.INVALID_STATE));
    }

    @Test
    void promotionIsRecordedAuditedAndHandedToTheReleaseService() {
        var seed = new ModelSeed(jdbc, true);
        UUID key = UUID.randomUUID();

        long id = adapter.promote("v3", "v2", "v3", key);

        assertThat(adapter.promote("v3", "v2", "v3", key)).as("ten sam klucz").isEqualTo(id);
        var status = adapter.promotion(id);
        assertThat(status.kind()).isEqualTo(PromotionKind.PROMOTE);
        assertThat(status.status()).isEqualTo(PromotionStatus.RUNNING);
        assertThat(status.fromVersion()).isEqualTo("v2");
        assertThat(status.toVersion()).isEqualTo("v3");
        assertThat(events.stream(PromotionRequested.class))
                .containsExactly(new PromotionRequested(id, PromotionKind.PROMOTE, "v2", "v3"));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM core.audit_log WHERE action = 'MODEL_PROMOTION_STARTED' AND target_id = 'v3'
                  AND details ->> 'promotion_id' = ?""", Integer.class, String.valueOf(id))).isEqualTo(1);
        assertThat(adapter.detail("v3").promotable()).as("procedura w toku").isFalse();
        assertThat(seed.v3).isPositive();
    }

    @Test
    void promotionAndAuditNameTheSignedInAdministrator() {
        new ModelSeed(jdbc, true);
        Long userId = jdbc.queryForObject("""
                INSERT INTO core.app_user (username, password_hash, password_changed_at)
                VALUES ('p09-admin', 'example-hash', now()) RETURNING id""", Long.class);
        var admin = users.loadUserByUsername("p09-admin");
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(admin, null, admin.getAuthorities()));
        try {
            long id = adapter.promote("v3", "v2", "v3", UUID.randomUUID());

            assertThat(jdbc.queryForObject("SELECT actor_user_id FROM ml.model_promotion WHERE id = ?", Long.class, id))
                    .isEqualTo(userId);
            assertThat(jdbc.queryForObject("""
                    SELECT actor_user_id FROM core.audit_log WHERE action = 'MODEL_PROMOTION_STARTED'
                      AND details ->> 'promotion_id' = ?""", Long.class, String.valueOf(id))).isEqualTo(userId);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * Review #105: ponowienie po zakończonej procedurze (np. po timeoucie przeglądarki) zwraca tę samą procedurę, choć
     * champion jest już inny. W seedzie champion v2 przywraca v1 (odpowiednik „v3 → v2” z review).
     */
    @Test
    void rollbackReplayAfterTheProcedureFinishedReturnsTheSameProcedure() {
        new ModelSeed(jdbc, true);
        UUID key = UUID.randomUUID();
        long id = adapter.rollback("v1", key);
        finish(id, "v2", "v1");

        assertThat(adapter.rollback("v1", key)).isEqualTo(id);
        assertThatThrownBy(() -> adapter.rollback("v2", key)).as("ten sam klucz, inna wersja docelowa")
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.code()).isEqualTo(ConflictException.IDEMPOTENCY_KEY_REUSED));
    }

    @Test
    void promotionReplayAfterTheProcedureFinishedReturnsTheSameProcedure() {
        new ModelSeed(jdbc, true);
        UUID key = UUID.randomUUID();
        long id = adapter.promote("v3", "v2", "v3", key);
        finish(id, "v2", "v3");

        assertThat(adapter.promote("v3", "v2", "v3", key)).isEqualTo(id);
        assertThatThrownBy(() -> adapter.rollback("v3", key)).as("ten sam klucz, inny rodzaj procedury")
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.code()).isEqualTo(ConflictException.IDEMPOTENCY_KEY_REUSED));
    }

    /** To, co zrobi R08: procedura DONE, poprzedni champion archiwalny, docelowy model championem. */
    private void finish(long promotionId, String from, String to) {
        jdbc.update("UPDATE ml.model_promotion SET status = 'DONE', finished_at = now() WHERE id = ?", promotionId);
        jdbc.update("UPDATE ml.model_registry SET status = 'archived' WHERE model_version = ?", from);
        jdbc.update("""
                UPDATE ml.model_registry SET status = 'champion', lambda_version = coalesce(lambda_version, 15)
                WHERE model_version = ?""", to);
    }

    /** Schemat wymaga modelu źródłowego dla promocji (V6); pierwszy champion wchodzi importem. */
    @Test
    void withoutAChampionTheChallengerIsNotPromotable() {
        var seed = new ModelSeed(jdbc, true);
        jdbc.update("UPDATE ml.model_registry SET status = 'archived' WHERE id = ?", seed.v2);

        assertThat(adapter.detail("v3").promotable()).isFalse();
        assertThatThrownBy(() -> adapter.promote("v3", null, "v3", UUID.randomUUID()))
                .isInstanceOf(ConflictException.class).hasMessageContaining("nie jest promowalny");
    }

    @Test
    void rejectionStoresTheReasonAndRepeatsIdempotently() {
        new ModelSeed(jdbc, true);

        adapter.reject("v3", "Gorszy w przekroju domeny lub generatora: blog", UUID.randomUUID());
        adapter.reject("v3", " Gorszy w przekroju domeny lub generatora: blog ", UUID.randomUUID());

        assertThat(adapter.detail("v3").model().status()).isEqualTo(ModelStatus.REJECTED);
        assertThat(jdbc.queryForObject("SELECT rejected_reason FROM ml.model_registry WHERE model_version = 'v3'",
                String.class)).isEqualTo("Gorszy w przekroju domeny lub generatora: blog");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM core.audit_log WHERE action = 'MODEL_REJECTED'",
                Integer.class)).isEqualTo(1);
        assertThatThrownBy(() -> adapter.reject("v3", "inny powód", UUID.randomUUID()))
                .isInstanceOf(ConflictException.class);
    }

    private static OffsetDateTime at(java.sql.Timestamp timestamp) {
        return timestamp.toInstant().atOffset(ZoneOffset.UTC);
    }
}
