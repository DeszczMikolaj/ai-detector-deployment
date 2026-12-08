-- V2: użytkownicy, próby logowania, ustawienia i dziennik audytu (etap IV, rys. 17; WF-A-01, WF-A-12).
-- Konwencje (podrozdz. 7.2): klucze bigint generated always as identity, wyliczenia jako text z CHECK,
-- czas w timestamptz (UTC), jsonb tylko dla danych, po których panel nie filtruje.

CREATE TABLE core.app_user (
    id                  bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username            text        NOT NULL CHECK (username <> ''),
    password_hash       text        NOT NULL,  -- Argon2id (M08)
    role                text        NOT NULL DEFAULT 'ADMIN' CHECK (role IN ('ADMIN')),
    enabled             boolean     NOT NULL DEFAULT true,  -- jedyna blokada per konto: wyłączenie przez administratora
    last_login_at       timestamptz,
    password_changed_at timestamptz,
    created_at          timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX app_user_username_lower_key ON core.app_user (lower(username));

-- Blokada logowania per para (login, IP), także dla nieistniejących loginów: bez klucza obcego (U-07).
-- Jedyne źródło blokady po nieudanych próbach: licznik per konto w app_user pozwalałby atakującemu z dowolnego
-- adresu zablokować administratora, więc tabela app_user go nie ma (odstępstwo od rys. 17 etapu IV, PR #61).
CREATE TABLE core.login_attempt (
    username_lower text        NOT NULL CHECK (username_lower = lower(username_lower)),
    ip             inet        NOT NULL,
    failed_count   integer     NOT NULL DEFAULT 0 CHECK (failed_count >= 0),
    window_start   timestamptz NOT NULL,
    locked_until   timestamptz,
    PRIMARY KEY (username_lower, ip)
);

CREATE TABLE core.app_setting (
    key         text        PRIMARY KEY CHECK (key ~ '^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$'),
    value       jsonb       NOT NULL,
    description text        NOT NULL,
    updated_by  bigint      REFERENCES core.app_user (id) ON DELETE RESTRICT,  -- null: wartość domyślna z migracji
    updated_at  timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE core.audit_log (
    id            bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    at            timestamptz NOT NULL DEFAULT now(),
    actor_user_id bigint      REFERENCES core.app_user (id) ON DELETE RESTRICT,  -- null = system
    action        text        NOT NULL CHECK (action <> ''),
    target_type   text        NOT NULL CHECK (target_type <> ''),
    target_id     text,
    details       jsonb
);
CREATE INDEX audit_log_at_idx ON core.audit_log (at DESC);
CREATE INDEX audit_log_target_idx ON core.audit_log (target_type, target_id);

-- Dziennik audytu tylko do dopisywania (tab. 29).
REVOKE UPDATE, DELETE ON core.audit_log FROM tai_app;

GRANT SELECT ON core.login_attempt, core.app_setting, core.audit_log TO tai_readonly;
