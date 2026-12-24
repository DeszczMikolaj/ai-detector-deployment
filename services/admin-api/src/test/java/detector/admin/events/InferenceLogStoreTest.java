package detector.admin.events;

import static detector.admin.events.InferenceLogFixtures.PARSER;
import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.PostgresContainerConfiguration;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Zapis logu ocen na prawdziwej bazie (rola {@code tai_app}) i przepływ konsumenta: kolejka w pamięci → parser →
 * {@code obs.inference_log}. Fikstury mają daty z grudnia 2026, a migracja tworzy partycje od bieżącego miesiąca,
 * więc test sam tworzy partycję grudnia (DDL w transakcji testu jest wycofywany).
 */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
@Transactional
class InferenceLogStoreTest {

    @Autowired
    JdbcTemplate jdbc;

    InferenceLogStore store;
    InMemoryQueue queue;
    InferenceLogConsumer consumer;

    @BeforeEach
    void setUp() {
        jdbc.queryForList("SELECT obs.maintain_partitions('2026-12-01'::date)", String.class);
        store = new InferenceLogStore(jdbc);
        queue = new InMemoryQueue();
        consumer = new InferenceLogConsumer(queue, new InferenceLogParser(store::featureNames), store, 10,
                Duration.ZERO, Duration.ZERO);
    }

    private Map<String, Object> row(String requestId) {
        return jdbc.queryForMap("SELECT * FROM obs.inference_log WHERE request_id = ?::uuid", requestId);
    }

    @Test
    void readsFeatureNamesOfTheSeededSchema() {
        assertThat(store.featureNames("2")).get().asList().hasSize(38).startsWith("Token_Count");
        assertThat(store.featureNames("9")).isEmpty();
    }

    @Test
    void storesEveryValidFixtureWithAllColumns() {
        for (Path fixture : InferenceLogFixtures.valid()) {
            assertThat(store.insert(PARSER.parse(InferenceLogFixtures.read(fixture))))
                    .as(fixture.getFileName().toString()).isEqualTo(InferenceLogStore.Outcome.STORED);
        }

        Map<String, Object> evaluation = row("0193b2a4-7c1e-7f00-8000-000000000102");
        assertThat(evaluation).containsEntry("model_version", "v1.1").containsEntry("category", "ambiguous")
                .containsEntry("window_count", 8).containsEntry("out_of_distribution", true)
                .containsEntry("processing_ms", 2310);
        assertThat(jdbc.queryForObject("""
                SELECT cardinality(features) FROM obs.inference_log
                 WHERE request_id = '0193b2a4-7c1e-7f00-8000-000000000102'""", Integer.class)).isEqualTo(38);
        assertThat(jdbc.queryForList("""
                SELECT unnest(ood_features) FROM obs.inference_log
                 WHERE request_id = '0193b2a4-7c1e-7f00-8000-000000000102'""", String.class))
                .containsExactly("Zipf_MAPE", "RQA_Determinism", "NVG_Clustering");

        Map<String, Object> rejection = row("0193b2a4-7c1e-7f00-8000-000000000103");
        assertThat(rejection).containsEntry("error_code", "TEXT_TOO_LONG").containsEntry("token_count", null)
                .containsEntry("features", null);
    }

    @Test
    void secondDeliveryIsADuplicate() {
        InferenceLogMessage m = PARSER.parse(InferenceLogFixtures.read("evaluated-whole.json"));

        assertThat(store.insert(m)).isEqualTo(InferenceLogStore.Outcome.STORED);
        assertThat(store.insert(m)).isEqualTo(InferenceLogStore.Outcome.DUPLICATE);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM obs.inference_log WHERE request_id = ?::uuid",
                Integer.class, m.requestId().toString())).isOne();
    }

    @Test
    void consumerStoresValidMessagesAndDeletesThem() {
        for (Path fixture : InferenceLogFixtures.valid()) {
            queue.send(InferenceLogFixtures.read(fixture));
        }

        InferenceLogConsumer.Poll poll = consumer.pollOnce();

        int valid = InferenceLogFixtures.valid().size();
        assertThat(poll).isEqualTo(new InferenceLogConsumer.Poll(valid, valid, 0, 0, false));
        assertThat(queue.remaining()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM obs.inference_log", Integer.class)).isEqualTo(valid);
    }

    @Test
    void consumerDeletesARedeliveredMessageWithoutASecondRow() {
        String body = InferenceLogFixtures.read("evaluated-whole.json");
        queue.send(body);
        queue.send(body);

        assertThat(consumer.pollOnce()).isEqualTo(new InferenceLogConsumer.Poll(2, 1, 1, 0, false));
        assertThat(queue.remaining()).isZero();
    }

    @Test
    void consumerLeavesInvalidMessagesInTheQueueUntilTheDeadLetterQueue() {
        queue.send(InferenceLogFixtures.read("evaluated-whole.json"));
        for (Path fixture : InferenceLogFixtures.invalid()) {
            queue.send(InferenceLogFixtures.read(fixture));
        }
        int invalid = InferenceLogFixtures.invalid().size();

        assertThat(consumer.pollOnce()).isEqualTo(new InferenceLogConsumer.Poll(invalid + 1, 1, 0, invalid, false));
        assertThat(queue.deleted()).containsExactly("m0");
        assertThat(queue.remaining()).isEqualTo(invalid);
    }

    @Test
    void consumerLeavesAMessageRejectedByTheTableConstraints() {
        // Brak partycji dla roku 2031: zapis narusza ograniczenie tabeli, więc wiadomość zostaje w kolejce.
        var doc = InferenceLogFixtures.object("evaluated-whole.json");
        doc.put("created_at", "2031-01-01T00:00:00Z");
        queue.send(doc.toString());

        assertThat(consumer.pollOnce()).isEqualTo(new InferenceLogConsumer.Poll(1, 0, 0, 1, false));
        assertThat(queue.remaining()).isOne();
    }

    @Test
    void emptyQueueIsNotAFailure() {
        assertThat(consumer.pollOnce()).isEqualTo(new InferenceLogConsumer.Poll(0, 0, 0, 0, false));
        assertThat(queue.remaining()).isZero();
    }
}
