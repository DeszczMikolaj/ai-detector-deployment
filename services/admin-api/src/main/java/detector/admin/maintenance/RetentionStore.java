package detector.admin.maintenance;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Zapytania retencji (etap IV, UC-S2, rys. 25): agregaty tygodniowe dla usuwanych partycji, partycje logu ocen
 * i usuwanie starych zdarzeń jobów.
 */
public class RetentionStore {

    /** Najczęstsze cechy OOD w agregacie tygodnia ({@code FeatureCount} w widoku dryfu). */
    static final int TOP_OOD_FEATURES = 10;

    /**
     * Brakujące agregaty tygodni, w których są oceny sprzed {@code ?} (początek najstarszej zachowanej partycji).
     * Tydzień to ISO (od poniedziałku) w UTC i obejmuje wszystkie swoje oceny, także z partycji, która zostaje —
     * po 90 dniach tydzień jest kompletny. Odrzucenia ({@code error_code}) nie wchodzą do agregatów (V7).
     * Przedziały histogramu: [0; 0,1) … [0,9; 1], czyli {@code width_bucket} z wartością 1 w ostatnim przedziale.
     */
    static final String AGGREGATE_WEEKS = """
            INSERT INTO obs.drift_weekly_summary (model_version, week_start, request_count, ood_count,
                                                  prediction_histogram, top_ood_features)
            WITH weeks AS (
                SELECT DISTINCT date_trunc('week', created_at AT TIME ZONE 'UTC')::date AS week_start
                  FROM obs.inference_log
                 WHERE created_at < ? AND error_code IS NULL
            ), evaluated AS (
                SELECT l.model_version, w.week_start, l.ai_probability, l.out_of_distribution, l.ood_features
                  FROM obs.inference_log l
                  JOIN weeks w ON l.created_at >= (w.week_start::timestamp AT TIME ZONE 'UTC')
                              AND l.created_at < ((w.week_start + 7)::timestamp AT TIME ZONE 'UTC')
                 WHERE l.error_code IS NULL
            ), hist AS (
                SELECT model_version, week_start, least(width_bucket(ai_probability, 0, 1, 10), 10) AS bin,
                       count(*) AS n
                  FROM evaluated
                 GROUP BY model_version, week_start, bin
            ), ood AS (
                SELECT model_version, week_start, feature, count(*) AS n,
                       row_number() OVER (PARTITION BY model_version, week_start
                                          ORDER BY count(*) DESC, feature) AS rank
                  FROM evaluated, unnest(ood_features) AS feature
                 GROUP BY model_version, week_start, feature
            )
            SELECT e.model_version, e.week_start, count(*), count(*) FILTER (WHERE e.out_of_distribution),
                   (SELECT array_agg(coalesce(h.n, 0)::integer ORDER BY b.bin)
                      FROM generate_series(1, 10) AS b(bin)
                      LEFT JOIN hist h
                        ON h.bin = b.bin AND h.model_version = e.model_version AND h.week_start = e.week_start),
                   coalesce((SELECT jsonb_agg(jsonb_build_object('feature', o.feature, 'count', o.n) ORDER BY o.rank)
                               FROM ood o
                              WHERE o.model_version = e.model_version AND o.week_start = e.week_start
                                AND o.rank <= %d), '[]'::jsonb)
              FROM evaluated e
             GROUP BY e.model_version, e.week_start
            ON CONFLICT (model_version, week_start) DO NOTHING""".formatted(TOP_OOD_FEATURES);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public RetentionStore(JdbcTemplate jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    /** Wynik przebiegu partycji: liczba nowych agregatów i lista zmian zwrócona przez funkcję. */
    public record PartitionResult(int weeksAggregated, List<String> changes) {
    }

    /**
     * Agregaty tygodni z usuwanych partycji, potem {@code obs.maintain_partitions} — w jednej transakcji, więc
     * partycja nie zniknie bez agregatów (komentarz funkcji w V7). Funkcja usuwa partycję, gdy jej górna granica
     * nie jest późniejsza niż {@code today − retentionDays}; jej wiersze to dokładnie oceny sprzed początku miesiąca
     * tej daty, stąd granica agregacji bez czytania katalogu partycji.
     */
    public PartitionResult maintainPartitions(LocalDate today, int retentionDays, int monthsAhead) {
        Instant oldestKept = today.minusDays(retentionDays).withDayOfMonth(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        return tx.execute(status -> {
            int weeks = jdbc.update(AGGREGATE_WEEKS, Timestamp.from(oldestKept));
            List<String> changes = jdbc.queryForList("SELECT obs.maintain_partitions(?::date, ?, ?)", String.class,
                    today.toString(), retentionDays, monthsAhead);
            return new PartitionResult(weeks, changes);
        });
    }

    /** Usuwa zdarzenia jobów odebrane przed {@code before}; zwraca liczbę usuniętych. */
    public int deleteJobEventsBefore(Instant before) {
        return jdbc.update("DELETE FROM ml.job_event WHERE received_at < ?", Timestamp.from(before));
    }
}
