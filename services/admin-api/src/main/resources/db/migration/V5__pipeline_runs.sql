-- V5: uruchomienia douczania, wejście, etapy, joby Batch i zdarzenia (etap IV, rys. 18 i 20, tab. 23;
-- ADR-0013; WF-P-01…13). Wartości RunStatus, StepCode, StepState, BatchState i JobKind są zgodne z rekordami
-- widoków panelu (P03). Klucze obce do ml.model_registry i ml.dataset_snapshot dodaje V6.

CREATE TABLE ml.pipeline_run (
    id                         bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    status                     text        NOT NULL DEFAULT 'QUEUED'
        CHECK (status IN ('QUEUED', 'VALIDATING', 'GENERATING', 'EXTRACTING', 'TRAINING', 'EVALUATING',
                          'AWAITING_DECISION', 'PROMOTING', 'PROMOTED', 'REJECTED', 'FAILED', 'CANCELLED')),
    current_step               text        CHECK (current_step IN ('VALIDATE', 'GENERATE', 'EXTRACT', 'TRAIN', 'EVALUATE', 'DECIDE')),
    version                    bigint      NOT NULL DEFAULT 0 CHECK (version >= 0),  -- +1 przy każdym zdarzeniu (polling z 204)
    queue                      text        NOT NULL CHECK (queue IN ('spot', 'ondemand')),
    generator_id               smallint    NOT NULL REFERENCES ml.llm_catalog (id) ON DELETE RESTRICT,
    prompt_template_id         bigint      NOT NULL REFERENCES ml.prompt_template (id) ON DELETE RESTRICT,
    champion_model_id_at_start bigint,  -- P6; klucz obcy: V6
    retry_of_run_id            bigint      REFERENCES ml.pipeline_run (id) ON DELETE RESTRICT,
    idempotency_key            uuid        NOT NULL UNIQUE,
    train_snapshot_id          bigint,  -- po TRAIN; klucz obcy: V6
    challenger_model_id        bigint,  -- po TRAIN; klucz obcy: V6
    failure_code               text        CHECK (failure_code ~ '^[A-Z][A-Z0-9_]*$'),
    failure_message            text,
    created_by                 bigint      REFERENCES core.app_user (id) ON DELETE RESTRICT,
    created_at                 timestamptz NOT NULL DEFAULT now(),
    finished_at                timestamptz,
    -- Stan końcowy ⇔ finished_at (tab. 23).
    CONSTRAINT pipeline_run_terminal_finished CHECK (
        (status IN ('PROMOTED', 'REJECTED', 'FAILED', 'CANCELLED')) = (finished_at IS NOT NULL)),
    -- Kod błędu ma tylko uruchomienie FAILED (BELOW_THRESHOLD, GENERATION_INCOMPLETE, SCHEMA_GATE, TIMEOUT…).
    CONSTRAINT pipeline_run_failed_has_code CHECK ((status = 'FAILED') = (failure_code IS NOT NULL)),
    CONSTRAINT pipeline_run_not_retry_of_self CHECK (retry_of_run_id <> id)
);
-- Najwyżej jedno aktywne uruchomienie, łącznie z AWAITING_DECISION i PROMOTING (P5, tab. 23).
CREATE UNIQUE INDEX pipeline_run_one_active ON ml.pipeline_run ((true))
    WHERE status NOT IN ('PROMOTED', 'REJECTED', 'FAILED', 'CANCELLED');

-- Wejście zamrożone przy utworzeniu uruchomienia (P4).
CREATE TABLE ml.pipeline_run_input (
    run_id          bigint  NOT NULL REFERENCES ml.pipeline_run (id) ON DELETE RESTRICT,
    sample_id       bigint  NOT NULL REFERENCES core.sample (id) ON DELETE RESTRICT,
    included        boolean NOT NULL DEFAULT true,
    -- TOKEN_RANGE i NO_AI_SAMPLE według rys. 18; LANGUAGE_PL i ENCODING: pozostałe kontrole VALIDATE (U-33).
    excluded_reason text    CHECK (excluded_reason IN ('TOKEN_RANGE', 'LANGUAGE_PL', 'ENCODING', 'NO_AI_SAMPLE')),
    PRIMARY KEY (run_id, sample_id),
    CONSTRAINT pipeline_run_input_excluded_has_reason CHECK (included = (excluded_reason IS NULL))
);
CREATE INDEX pipeline_run_input_sample_idx ON ml.pipeline_run_input (sample_id);

CREATE TABLE ml.pipeline_step (
    run_id         bigint      NOT NULL REFERENCES ml.pipeline_run (id) ON DELETE RESTRICT,
    step_code      text        NOT NULL CHECK (step_code IN ('VALIDATE', 'GENERATE', 'EXTRACT', 'TRAIN', 'EVALUATE', 'DECIDE')),
    state          text        NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING', 'RUNNING', 'DONE', 'FAILED', 'SKIPPED')),
    attempt        smallint    NOT NULL DEFAULT 1 CHECK (attempt >= 1),
    progress_done  integer     CHECK (progress_done >= 0),
    progress_total integer     CHECK (progress_total >= 0),
    params_s3_uri  text        CHECK (params_s3_uri LIKE 's3://%'),
    started_at     timestamptz,
    finished_at    timestamptz,
    PRIMARY KEY (run_id, step_code),
    CONSTRAINT pipeline_step_progress CHECK (progress_done <= progress_total)
);

CREATE TABLE ml.pipeline_job (
    aws_job_id    text        PRIMARY KEY,
    run_id        bigint      NOT NULL REFERENCES ml.pipeline_run (id) ON DELETE RESTRICT,
    step_code     text        NOT NULL CHECK (step_code IN ('VALIDATE', 'GENERATE', 'EXTRACT', 'TRAIN', 'EVALUATE')),
    kind          text        NOT NULL CHECK (kind IN ('VALIDATE', 'GENERATE', 'EXTRACT', 'TRAIN', 'EVALUATE')),
    queue         text        NOT NULL CHECK (queue IN ('spot', 'ondemand')),
    state         text        NOT NULL
        CHECK (state IN ('SUBMITTED', 'PENDING', 'RUNNABLE', 'STARTING', 'RUNNING', 'SUCCEEDED', 'FAILED')),
    attempt       smallint    NOT NULL DEFAULT 1 CHECK (attempt >= 1),
    array_size    integer     CHECK (array_size >= 2),  -- tylko rodzic array joba
    parent_job_id text        REFERENCES ml.pipeline_job (aws_job_id) ON DELETE RESTRICT,
    chunk_index   integer     CHECK (chunk_index >= 0),
    status_reason text,
    log_stream    text,
    created_at    timestamptz NOT NULL DEFAULT now(),
    started_at    timestamptz,
    stopped_at    timestamptz,
    updated_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pipeline_job_child_has_chunk CHECK ((parent_job_id IS NULL) OR (chunk_index IS NOT NULL))
);
CREATE INDEX pipeline_job_run_idx ON ml.pipeline_job (run_id);
CREATE INDEX pipeline_job_state_updated_idx ON ml.pipeline_job (state, updated_at);  -- RUNNABLE ponad 15 min

-- Każde zdarzenie z job-events: INSERT … ON CONFLICT DO NOTHING w transakcji zmiany stanu (deduplikacja
-- dostarczania „co najmniej raz”, tab. 23). Retencja 30 dni (maintenance, R07).
CREATE TABLE ml.job_event (
    event_id    text        PRIMARY KEY,  -- id zdarzenia EventBridge albo event_id workera (job-event.v1)
    source      text        NOT NULL CHECK (source IN ('batch', 'worker')),
    run_id      bigint      REFERENCES ml.pipeline_run (id) ON DELETE RESTRICT,  -- null: job spoza znanych uruchomień
    aws_job_id  text,
    type        text        NOT NULL,
    emitted_at  timestamptz,
    received_at timestamptz NOT NULL DEFAULT now(),
    payload     jsonb       NOT NULL,
    applied     boolean     NOT NULL DEFAULT false  -- false: zapisane, ale nie zmieniło stanu (np. po stanie końcowym)
);
CREATE INDEX job_event_received_idx ON ml.job_event (received_at);
CREATE INDEX job_event_run_idx ON ml.job_event (run_id);

-- Odwołania z core do uruchomień (rys. 17).
ALTER TABLE core.sample_check
    ADD CONSTRAINT sample_check_run_fk FOREIGN KEY (run_id) REFERENCES ml.pipeline_run (id) ON DELETE RESTRICT;
ALTER TABLE core.sample_features
    ADD CONSTRAINT sample_features_run_fk FOREIGN KEY (extracted_in_run_id) REFERENCES ml.pipeline_run (id) ON DELETE RESTRICT;
ALTER TABLE core.sample_lineage
    ADD CONSTRAINT sample_lineage_run_fk FOREIGN KEY (generated_in_run_id) REFERENCES ml.pipeline_run (id) ON DELETE RESTRICT;
