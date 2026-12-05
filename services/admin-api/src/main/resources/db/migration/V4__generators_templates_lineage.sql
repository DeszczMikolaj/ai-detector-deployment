-- V4: katalog generatorów, szablony promptów i pochodzenie próbek AI (etap IV, rys. 17–18, tab. 23; ADR-0014).

CREATE TABLE ml.llm_catalog (
    id           smallint    GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    family       text        NOT NULL CHECK (family ~ '^[a-z0-9][a-z0-9._-]*$'),
    version      text        NOT NULL CHECK (version <> ''),
    quantization text        NOT NULL CHECK (quantization <> ''),
    runtime      text        NOT NULL CHECK (runtime <> ''),
    s3_uri       text        NOT NULL UNIQUE CHECK (s3_uri LIKE 's3://%'),
    sha256       char(64)    NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    size_bytes   bigint      NOT NULL CHECK (size_bytes > 0),
    license      text        NOT NULL,
    hf_repo      text,
    hf_revision  text,
    active       boolean     NOT NULL DEFAULT true,
    added_at     timestamptz NOT NULL DEFAULT now(),
    added_by     bigint      REFERENCES core.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT llm_catalog_family_version_quantization_key UNIQUE (family, version, quantization)
);

-- Wersja szablonu jest niezmienna: zmiana treści to nowa wersja; aplikacja zmienia tylko kolumnę active.
CREATE TABLE ml.prompt_template (
    id            bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name          text        NOT NULL CHECK (name ~ '^[a-z0-9][a-z0-9-]*$'),
    version       integer     NOT NULL CHECK (version >= 1),
    mode          text        NOT NULL CHECK (mode IN ('continuation', 'paraphrase')),
    template_text text        NOT NULL CHECK (template_text <> ''),
    params        jsonb       NOT NULL DEFAULT '{}'::jsonb,  -- temperatura, top-p, długość
    active        boolean     NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL DEFAULT now(),
    created_by    bigint      REFERENCES core.app_user (id) ON DELETE RESTRICT,
    CONSTRAINT prompt_template_name_version_key UNIQUE (name, version)
);
REVOKE UPDATE ON ml.prompt_template FROM tai_app;
GRANT UPDATE (active) ON ml.prompt_template TO tai_app;

CREATE TABLE core.sample_lineage (
    generated_sample_id bigint   PRIMARY KEY REFERENCES core.sample (id) ON DELETE RESTRICT,
    source_sample_id    bigint   NOT NULL REFERENCES core.sample (id) ON DELETE RESTRICT,
    generator_id        smallint NOT NULL REFERENCES ml.llm_catalog (id) ON DELETE RESTRICT,
    prompt_template_id  bigint   NOT NULL REFERENCES ml.prompt_template (id) ON DELETE RESTRICT,
    seed                bigint   NOT NULL CHECK (seed >= 0),
    attempts            smallint NOT NULL CHECK (attempts BETWEEN 1 AND 10),
    generation_params   jsonb    NOT NULL DEFAULT '{}'::jsonb,  -- parametry i powody odrzuconych prób
    generated_in_run_id bigint,  -- klucz obcy do ml.pipeline_run: V5
    CONSTRAINT sample_lineage_not_self CHECK (generated_sample_id <> source_sample_id),
    -- Idempotentny ingest próbek AI (P3): jedna próbka na (źródło, generator, szablon) (tab. 23).
    CONSTRAINT sample_lineage_source_generator_template_key UNIQUE (source_sample_id, generator_id, prompt_template_id)
);

GRANT SELECT ON core.sample_lineage TO tai_readonly;
