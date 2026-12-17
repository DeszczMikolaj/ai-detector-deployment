-- V6: snapshoty zbiorów, rejestr modeli, ewaluacja i promocje (etap IV, rys. 19 i 21, tab. 23 i 28;
-- D3, D5, D7; ADR-0012, ADR-0019…0021, ADR-0023).

CREATE TABLE ml.dataset_snapshot (
    id                bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    purpose           text        NOT NULL CHECK (purpose IN ('train', 'test')),
    name              text        NOT NULL UNIQUE CHECK (name ~ '^[a-z0-9][a-z0-9.-]*$'),  -- np. test-2026-11
    feature_schema_id smallint    NOT NULL REFERENCES core.feature_schema (id) ON DELETE RESTRICT,
    pool_policy       jsonb       NOT NULL,  -- nazwa, wersja i parametry zasady puli (ADR-0019)
    split_policy      jsonb       NOT NULL,  -- np. group-hash / split-v1 (ADR-0026)
    manifest_s3_uri   text        CHECK (manifest_s3_uri LIKE 's3://%'),
    manifest_sha256   char(64)    CHECK (manifest_sha256 ~ '^[0-9a-f]{64}$'),
    features_s3_uri   text        CHECK (features_s3_uri LIKE 's3://%'),
    features_sha256   char(64)    CHECK (features_sha256 ~ '^[0-9a-f]{64}$'),
    sample_count      integer     NOT NULL CHECK (sample_count >= 0),
    counts            jsonb       NOT NULL DEFAULT '{}'::jsonb,
    created_in_run_id bigint      REFERENCES ml.pipeline_run (id) ON DELETE RESTRICT,  -- null: seed-v1, test-2026-11
    created_by        bigint      REFERENCES core.app_user (id) ON DELETE RESTRICT,
    created_at        timestamptz NOT NULL DEFAULT now(),
    frozen_at         timestamptz,
    retired_at        timestamptz,
    CONSTRAINT dataset_snapshot_retired_after_frozen CHECK (retired_at IS NULL OR (frozen_at IS NOT NULL AND retired_at >= frozen_at)),
    CONSTRAINT dataset_snapshot_manifest_pair CHECK ((manifest_s3_uri IS NULL) = (manifest_sha256 IS NULL)),
    CONSTRAINT dataset_snapshot_features_pair CHECK ((features_s3_uri IS NULL) = (features_sha256 IS NULL))
);
-- Jeden zamrożony, niewycofany zbiór testowy na wersję schematu cech (tab. 23, ADR-0020).
CREATE UNIQUE INDEX dataset_snapshot_one_current_test ON ml.dataset_snapshot (feature_schema_id)
    WHERE purpose = 'test' AND frozen_at IS NOT NULL AND retired_at IS NULL;

CREATE TABLE ml.dataset_snapshot_member (
    snapshot_id bigint NOT NULL REFERENCES ml.dataset_snapshot (id) ON DELETE RESTRICT,
    sample_id   bigint NOT NULL REFERENCES core.sample (id) ON DELETE RESTRICT,
    split       text   NOT NULL CHECK (split IN ('train', 'validation', 'test')),
    PRIMARY KEY (snapshot_id, sample_id)
);
CREATE INDEX dataset_snapshot_member_sample_idx ON ml.dataset_snapshot_member (sample_id);
-- Snapshot jest niezmienny (P3): członków tylko dopisujemy (tab. 29).
REVOKE UPDATE, DELETE ON ml.dataset_snapshot_member FROM tai_app;

-- Numer wersji modelu rezerwowany przy zleceniu treningu; luki po nieudanych treningach są akceptowane.
-- v1 i v1.1 istnieją przed pipeline'em, więc sekwencja zaczyna od 2.
CREATE SEQUENCE ml.model_version_seq AS bigint START WITH 2;

CREATE TABLE ml.model_registry (
    id                       bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    model_version            text        NOT NULL UNIQUE CHECK (model_version ~ '^v[1-9][0-9]*(\.[1-9][0-9]*)?$'),
    status                   text        NOT NULL CHECK (status IN ('challenger', 'champion', 'archived', 'rejected')),
    artifact_s3_uri          text        NOT NULL UNIQUE CHECK (artifact_s3_uri LIKE 's3://%/'),  -- prefiks models/vN/
    model_sha256             char(64)    NOT NULL CHECK (model_sha256 ~ '^[0-9a-f]{64}$'),  -- SHA-256 model.ubj
    -- SHA-256 checksums.json = MODEL_SHA256 wersji Lambdy (ADR-0023, pkt 6): przypina też metadata.json (progi)
    -- i feature_profile.json (OOD), więc podmiana progów przy niezmienionym model.ubj nie przejdzie inicjalizacji.
    artifact_sha256          char(64)    NOT NULL CHECK (artifact_sha256 ~ '^[0-9a-f]{64}$'),
    feature_schema_id        smallint    NOT NULL REFERENCES core.feature_schema (id) ON DELETE RESTRICT,
    train_snapshot_id        bigint      REFERENCES ml.dataset_snapshot (id) ON DELETE RESTRICT,
    pipeline_run_id          bigint      UNIQUE REFERENCES ml.pipeline_run (id) ON DELETE RESTRICT,  -- null dla v1 i v1.1
    spacy_model              text        NOT NULL,
    spacy_version            text        NOT NULL,
    xgboost_version          text        NOT NULL,
    features_package_version text        NOT NULL,
    git_commit               text        CHECK (git_commit ~ '^[0-9a-f]{40}$'),
    hyperparameters          jsonb       NOT NULL DEFAULT '{}'::jsonb,
    train_metrics            jsonb       NOT NULL DEFAULT '{}'::jsonb,
    lambda_version           integer     CHECK (lambda_version > 0),  -- cel rollbacku
    created_at               timestamptz NOT NULL DEFAULT now(),
    rejected_at              timestamptz,
    rejected_reason          text,
    -- rejected ⇔ rejected_at (tab. 23); odrzucenie zawsze z powodem (WF-M-07).
    CONSTRAINT model_registry_rejected_at CHECK ((status = 'rejected') = (rejected_at IS NOT NULL)),
    CONSTRAINT model_registry_rejected_reason CHECK (rejected_at IS NULL OR rejected_reason IS NOT NULL),
    -- Champion ma wersję Lambdy, na którą wskazuje alias (P7, rollback).
    CONSTRAINT model_registry_champion_has_lambda_version CHECK (status <> 'champion' OR lambda_version IS NOT NULL)
);
-- Dokładnie jeden champion po imporcie modelu v1.1 (D7, tab. 23).
CREATE UNIQUE INDEX model_registry_one_champion ON ml.model_registry ((true)) WHERE status = 'champion';

CREATE TABLE ml.evaluation_report (
    id                  bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    run_id              bigint      UNIQUE REFERENCES ml.pipeline_run (id) ON DELETE RESTRICT,  -- null: raport v1.1 (U-26)
    champion_model_id   bigint      REFERENCES ml.model_registry (id) ON DELETE RESTRICT,  -- null: bez championa
    challenger_model_id bigint      NOT NULL REFERENCES ml.model_registry (id) ON DELETE RESTRICT,
    test_snapshot_id    bigint      NOT NULL REFERENCES ml.dataset_snapshot (id) ON DELETE RESTRICT,
    promotable          boolean     NOT NULL,
    gates               jsonb       NOT NULL,  -- lista GateResult (evaluation-report.v1)
    report_s3_uri       text        NOT NULL CHECK (report_s3_uri LIKE 's3://%'),
    report_sha256       char(64)    NOT NULL CHECK (report_sha256 ~ '^[0-9a-f]{64}$'),
    created_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT evaluation_report_distinct_models CHECK (champion_model_id IS NULL OR champion_model_id <> challenger_model_id)
);

CREATE TABLE ml.evaluation_metric (
    id          bigint  GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    report_id   bigint  NOT NULL REFERENCES ml.evaluation_report (id) ON DELETE RESTRICT,
    model_id    bigint  NOT NULL REFERENCES ml.model_registry (id) ON DELETE RESTRICT,  -- oceniany model
    metric_name text    NOT NULL CHECK (metric_name ~ '^[a-z][a-z0-9_]*$'),
    slice_type  text    NOT NULL CHECK (slice_type IN ('ALL', 'DOMAIN', 'GENERATOR')),
    slice_value text,
    n           integer NOT NULL CHECK (n > 0),
    value       float8  NOT NULL,
    ci_low      float8,
    ci_high     float8,
    CONSTRAINT evaluation_metric_slice_value CHECK ((slice_type = 'ALL') = (slice_value IS NULL)),
    CONSTRAINT evaluation_metric_ci_order CHECK (ci_low IS NULL OR ci_high IS NULL OR ci_low <= ci_high),
    -- NULLS NOT DISTINCT: wycinek ALL (slice_value = null) też jest unikalny.
    CONSTRAINT evaluation_metric_key UNIQUE NULLS NOT DISTINCT (report_id, model_id, metric_name, slice_type, slice_value)
);

-- Promocja, rollback i import modelu v1.1 (tab. 28, rys. 24; U-26).
CREATE TABLE ml.model_promotion (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind            text        NOT NULL CHECK (kind IN ('promote', 'rollback', 'import')),
    from_model_id   bigint      REFERENCES ml.model_registry (id) ON DELETE RESTRICT,
    to_model_id     bigint      NOT NULL REFERENCES ml.model_registry (id) ON DELETE RESTRICT,
    run_id          bigint      REFERENCES ml.pipeline_run (id) ON DELETE RESTRICT,
    -- Bez kolumny kroku (tab. 28): release-client (InferenceReleasePort) zwraca wynik albo wyjątek dopiero po całej
    -- procedurze, więc kroku pośredniego nie ma kto zapisać; miejsce przerwania opisuje error (PR #61).
    status         text        NOT NULL DEFAULT 'RUNNING' CHECK (status IN ('RUNNING', 'DONE', 'FAILED')),
    lambda_version  integer     CHECK (lambda_version > 0),
    reason          text,
    error           text,
    idempotency_key uuid        NOT NULL UNIQUE,
    actor_user_id   bigint      REFERENCES core.app_user (id) ON DELETE RESTRICT,
    started_at      timestamptz NOT NULL DEFAULT now(),
    finished_at     timestamptz,
    CONSTRAINT model_promotion_import_has_no_source CHECK ((kind = 'import') = (from_model_id IS NULL)),
    CONSTRAINT model_promotion_distinct_models CHECK (from_model_id IS NULL OR from_model_id <> to_model_id),
    CONSTRAINT model_promotion_running_finished CHECK ((status = 'RUNNING') = (finished_at IS NULL)),
    CONSTRAINT model_promotion_failed_has_error CHECK (status <> 'FAILED' OR error IS NOT NULL)
);
-- Promocja i rollback wykluczają się (tab. 23).
CREATE UNIQUE INDEX model_promotion_one_running ON ml.model_promotion ((true)) WHERE status = 'RUNNING';
CREATE INDEX model_promotion_to_model_idx ON ml.model_promotion (to_model_id, finished_at);

-- Odwołania uruchomienia do modeli i snapshotu (rys. 18).
ALTER TABLE ml.pipeline_run
    ADD CONSTRAINT pipeline_run_champion_at_start_fk FOREIGN KEY (champion_model_id_at_start)
        REFERENCES ml.model_registry (id) ON DELETE RESTRICT,
    ADD CONSTRAINT pipeline_run_train_snapshot_fk FOREIGN KEY (train_snapshot_id)
        REFERENCES ml.dataset_snapshot (id) ON DELETE RESTRICT,
    ADD CONSTRAINT pipeline_run_challenger_fk FOREIGN KEY (challenger_model_id)
        REFERENCES ml.model_registry (id) ON DELETE RESTRICT;
