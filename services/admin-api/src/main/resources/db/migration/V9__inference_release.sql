-- Wydania kodu i konfiguracji usługi oceny uruchamiane z panelu (#57, ADR-0025). Promocje i rollbacki modelu są
-- w ml.model_promotion; tu wydania, które nie zmieniają modelu championa.
CREATE TABLE ml.inference_release (
    id            bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind          text        NOT NULL CHECK (kind IN ('code', 'config')),
    image_tag     text        CHECK (image_tag ~ '^[0-9a-f]{7,40}$'),
    status        text        NOT NULL DEFAULT 'RUNNING' CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED')),
    from_version  text        CHECK (from_version ~ '^[1-9][0-9]*$'),
    to_version    text        CHECK (to_version ~ '^[1-9][0-9]*$'),
    error         text,
    actor_user_id bigint      REFERENCES core.app_user (id) ON DELETE RESTRICT,  -- null = system
    started_at    timestamptz NOT NULL DEFAULT now(),
    finished_at   timestamptz,
    CONSTRAINT inference_release_code_has_tag CHECK ((kind = 'code') = (image_tag IS NOT NULL)),
    CONSTRAINT inference_release_running_finished CHECK ((status = 'RUNNING') = (finished_at IS NULL)),
    CONSTRAINT inference_release_failed_has_error CHECK (status <> 'FAILED' OR error IS NOT NULL),
    CONSTRAINT inference_release_succeeded_has_version CHECK (status <> 'SUCCEEDED' OR to_version IS NOT NULL)
);
CREATE UNIQUE INDEX inference_release_one_running ON ml.inference_release ((true)) WHERE status = 'RUNNING';
CREATE INDEX inference_release_started_idx ON ml.inference_release (started_at DESC);
