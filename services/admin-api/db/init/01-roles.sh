#!/usr/bin/env bash
# Role bazy danych (etap IV, tab. 29). Uruchamia go obraz postgres przy PIERWSZYM starcie z pustym wolumenem
# (/docker-entrypoint-initdb.d), jako superużytkownik POSTGRES_USER. Ten sam skrypt montuje docker-compose.yml
# i konfiguracja testów (Testcontainers), więc testy sprawdzają prawdziwe uprawnienia.
#
#   tai_owner     właściciel bazy, schematów i obiektów; NOLOGIN
#   tai_migrator  Flyway: loguje się i działa jako tai_owner (spring.flyway.init-sqls: SET ROLE tai_owner)
#   tai_app       aplikacja: DML bez DDL, wyjątki w migracjach (V1–V7)
#   tai_readonly  analizy: SELECT na ml i obs, na core bez sample_text i app_user
#
# Hasła wyłącznie ze zmiennych środowiskowych (lokalnie .env, na EC2 parametry SSM) — nic w repozytorium
# (AGENTS.md, zasada 2). Schematy, tabele i uprawnienia tworzą migracje Flyway, nie ten skrypt.
set -euo pipefail

: "${TAI_MIGRATOR_PASSWORD:?ustaw TAI_MIGRATOR_PASSWORD}"
: "${TAI_APP_PASSWORD:?ustaw TAI_APP_PASSWORD}"
: "${TAI_READONLY_PASSWORD:?ustaw TAI_READONLY_PASSWORD}"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    -v db="$POSTGRES_DB" \
    -v migrator_password="$TAI_MIGRATOR_PASSWORD" \
    -v app_password="$TAI_APP_PASSWORD" \
    -v readonly_password="$TAI_READONLY_PASSWORD" <<'SQL'
CREATE ROLE tai_owner NOLOGIN;
CREATE ROLE tai_migrator LOGIN PASSWORD :'migrator_password' IN ROLE tai_owner;
CREATE ROLE tai_app LOGIN PASSWORD :'app_password';
CREATE ROLE tai_readonly LOGIN PASSWORD :'readonly_password';

-- Właściciel bazy jest też właścicielem schematu public (pg_database_owner), więc Flyway działający jako
-- tai_owner zakłada tam tabelę historii migracji, a w V1 schematy core, ml i obs.
ALTER DATABASE :"db" OWNER TO tai_owner;
REVOKE CONNECT, TEMPORARY ON DATABASE :"db" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"db" TO tai_migrator, tai_app, tai_readonly;
SQL
