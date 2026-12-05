-- V1: schematy core, ml i obs oraz uprawnienia ról (etap IV, podrozdz. 7.9, tab. 29).
-- Role tworzy db/init/01-roles.sh; Flyway działa jako tai_owner (SET ROLE w spring.flyway.init-sqls),
-- więc tai_owner jest właścicielem wszystkich obiektów. Wyjątki od domyślnych uprawnień (tabele tylko do
-- dopisywania, kolumny do zmiany) nadają migracje, które tworzą te tabele.

CREATE SCHEMA core;  -- próbki, cechy, użytkownicy, audyt, ustawienia
CREATE SCHEMA ml;    -- uruchomienia, snapshoty, modele, ewaluacja, promocje
CREATE SCHEMA obs;   -- logi ocen (partycje) i agregaty driftu; bez kluczy obcych do core i ml

REVOKE ALL ON SCHEMA core, ml, obs FROM PUBLIC;
GRANT USAGE ON SCHEMA core, ml, obs TO tai_app, tai_readonly;

-- tai_app: DML na wszystkich tabelach, bez DDL (brak CREATE na schematach).
ALTER DEFAULT PRIVILEGES FOR ROLE tai_owner IN SCHEMA core, ml, obs
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO tai_app;
ALTER DEFAULT PRIVILEGES FOR ROLE tai_owner IN SCHEMA core, ml, obs
    GRANT USAGE, SELECT ON SEQUENCES TO tai_app;

-- tai_readonly: SELECT na ml i obs; w core nadawany tabela po tabeli (bez sample_text i app_user).
ALTER DEFAULT PRIVILEGES FOR ROLE tai_owner IN SCHEMA ml, obs
    GRANT SELECT ON TABLES TO tai_readonly;

-- Funkcje: wykonanie tylko po jawnym GRANT (np. obs.maintain_partitions w V7).
ALTER DEFAULT PRIVILEGES FOR ROLE tai_owner REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;
