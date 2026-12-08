-- V7: schemat obs — log ocen partycjonowany miesięcznie i tygodniowe agregaty driftu (etap IV, rys. 19 i 25,
-- tab. 24; ADR-0006, ADR-0007; D4, D6; WF-O-01, WF-O-02). Bez kluczy obcych: log nie zależy od stanu rejestru.
-- Retencja 90 dni przez odłączenie i usunięcie całych partycji (D6), a nie codzienny DELETE (ADR-0006).

-- Treść wiadomości inference-log.v1 (tab. 24, U-15). Bez surowego tekstu klienta (ADR-0006, WN-10).
-- Wiersz opisuje ocenę albo odrzucenie (etap IV, podrozdz. 6.1, krok 8; uzgodnione z M. Deszczem w PR #60):
-- przy odrzuceniu error_code ma kod z kontraktu usługi oceny 1.1, a pól wyniku nie ma. text_sha256 i char_count
-- dotyczą tekstu znormalizowanego (contracts/text/normalization.v1.md). Tekst pusty po normalizacji jest według
-- reguły błędem, nie ma więc hasha i usługa odrzuca go bez wpisu do logu; stąd char_count > 0 także przy odrzuceniu.
CREATE TABLE obs.inference_log (
    created_at             timestamptz NOT NULL,  -- czas zapytania, klucz partycji
    request_id             uuid        NOT NULL,  -- X-Request-Id
    received_at            timestamptz NOT NULL DEFAULT now(),
    model_version          text        NOT NULL,
    feature_schema_version text        NOT NULL,
    text_sha256            char(64)    NOT NULL CHECK (text_sha256 ~ '^[0-9a-f]{64}$'),
    char_count             integer     NOT NULL CHECK (char_count > 0),
    -- Kod odrzucenia, np. TEXT_TOO_LONG, TEXT_TOO_SHORT, TEXT_NOT_POLISH; zbiór otwarty jak w kontraktach (R01).
    error_code             text        CHECK (error_code ~ '^[A-Z][A-Z0-9_]*$'),
    token_count            integer     CHECK (token_count >= 0),  -- null tylko przy TEXT_TOO_LONG (przed tokenizacją)
    ai_probability         float8      CHECK (ai_probability BETWEEN 0 AND 1),
    logit                  float8,
    category               text        CHECK (category IN ('human_style', 'ambiguous', 'ai_style')),
    out_of_distribution    boolean,
    ood_features           text[]      NOT NULL DEFAULT '{}',  -- D4: nazwy cech zamiast tabeli z kluczem obcym
    top_features           text[]      NOT NULL DEFAULT '{}',
    features               float8[],
    window_count           integer     CHECK (window_count >= 1),
    mixed_content_flag     boolean,
    cold_start             boolean     NOT NULL DEFAULT false,
    processing_ms          integer     NOT NULL CHECK (processing_ms >= 0),
    -- Ocena ma komplet pól wyniku, odrzucenie nie ma żadnego (agregaty driftu liczą tylko oceny, R07).
    CONSTRAINT inference_log_outcome CHECK (CASE WHEN error_code IS NULL
        THEN num_nulls(token_count, ai_probability, logit, category, out_of_distribution, features, window_count,
                       mixed_content_flag) = 0
        ELSE num_nonnulls(ai_probability, logit, category, out_of_distribution, features, window_count,
                          mixed_content_flag) = 0
             AND cardinality(ood_features) = 0 AND cardinality(top_features) = 0
    END),
    -- Duplikaty z SQS odrzuca klucz główny (tab. 23); klucz partycji musi być jego częścią.
    PRIMARY KEY (created_at, request_id)
) PARTITION BY RANGE (created_at);

CREATE TABLE obs.drift_weekly_summary (
    model_version        text        NOT NULL,
    week_start           date        NOT NULL CHECK (extract(isodow FROM week_start) = 1),  -- poniedziałek
    request_count        bigint      NOT NULL CHECK (request_count >= 0),
    ood_count            bigint      NOT NULL CHECK (ood_count >= 0),
    ood_rate             float8      GENERATED ALWAYS AS (
                             CASE WHEN request_count = 0 THEN 0 ELSE ood_count::float8 / request_count END) STORED,
    prediction_histogram integer[]   NOT NULL CHECK (cardinality(prediction_histogram) = 10),
    top_ood_features     jsonb       NOT NULL DEFAULT '[]'::jsonb,
    feature_psi          jsonb       NOT NULL DEFAULT '{}'::jsonb,
    computed_at          timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (model_version, week_start),
    CONSTRAINT drift_weekly_summary_ood_le_requests CHECK (ood_count <= request_count)
);
-- Agregaty nie zawierają danych osobowych, więc nie podlegają retencji 90 dni (rys. 25).

-- Partycje: tworzy bieżący miesiąc i p_months_ahead kolejnych, usuwa partycje w całości starsze niż
-- p_retention_days. Wywołuje maintenance (R07) przy starcie instancji i raz na dobę — PO policzeniu agregatów
-- tygodniowych dla usuwanych tygodni. Granice partycji zawsze w UTC (SET TimeZone), niezależnie od sesji.
-- SECURITY DEFINER: DDL wykonuje właściciel schematu, a tai_app ma tylko EXECUTE (rys. 25).
CREATE FUNCTION obs.maintain_partitions(p_today date DEFAULT (now() AT TIME ZONE 'UTC')::date,
                                        p_retention_days integer DEFAULT 90,
                                        p_months_ahead integer DEFAULT 2)
    RETURNS SETOF text
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = pg_catalog, pg_temp
    SET "TimeZone" = 'UTC'
AS $$
DECLARE
    v_month  date;
    v_name   text;
    v_cutoff timestamptz;
    v_part   record;
BEGIN
    IF p_retention_days < 31 OR p_months_ahead < 0 THEN
        RAISE EXCEPTION 'maintain_partitions: retencja co najmniej 31 dni, p_months_ahead >= 0';
    END IF;

    FOR i IN 0..p_months_ahead LOOP
        v_month := (date_trunc('month', p_today) + make_interval(months => i))::date;
        v_name := format('inference_log_y%sm%s', to_char(v_month, 'YYYY'), to_char(v_month, 'MM'));
        IF to_regclass(format('obs.%I', v_name)) IS NULL THEN
            EXECUTE format('CREATE TABLE obs.%I PARTITION OF obs.inference_log FOR VALUES FROM (%L) TO (%L)',
                           v_name, v_month::timestamptz, (v_month + interval '1 month')::timestamptz);
            RETURN NEXT 'created obs.' || v_name;
        END IF;
    END LOOP;

    -- Partycja jest usuwana, gdy jej górna granica nie jest późniejsza niż próg retencji.
    v_cutoff := p_today::timestamptz - make_interval(days => p_retention_days);
    FOR v_part IN
        SELECT c.relname,
               (to_date(replace(substring(c.relname FROM '\d{4}m\d{2}$'), 'm', ''), 'YYYYMM')
                    + interval '1 month')::timestamptz AS upper_bound
          FROM pg_inherits i
          JOIN pg_class c ON c.oid = i.inhrelid
         WHERE i.inhparent = 'obs.inference_log'::regclass
           AND c.relname ~ '^inference_log_y\d{4}m\d{2}$'
         ORDER BY c.relname
    LOOP
        IF v_part.upper_bound <= v_cutoff THEN
            EXECUTE format('ALTER TABLE obs.inference_log DETACH PARTITION obs.%I', v_part.relname);
            EXECUTE format('DROP TABLE obs.%I', v_part.relname);
            RETURN NEXT 'dropped obs.' || v_part.relname;
        END IF;
    END LOOP;
END;
$$;

REVOKE ALL ON FUNCTION obs.maintain_partitions(date, integer, integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION obs.maintain_partitions(date, integer, integer) TO tai_app;

-- Partycje na bieżący miesiąc i dwa kolejne od razu po migracji; dalsze tworzy maintenance (R07).
SELECT obs.maintain_partitions();
