# admin-api

Panel administratora i backend ścieżki administracyjnej: Spring Boot 4.1, Java 21, Maven, szablony JTE (SSR) z htmx,
PostgreSQL 16 z migracjami Flyway (ADR-0011, ADR-0022, ADR-0024).

Stan: **szkielet (M01)**. Bez Spring Security (M08), klientów AWS (M02) i widoków panelu (P05–P10).

## Uruchomienie

Wymagania: JDK 21 i Docker (Testcontainers i Compose). Mavena nie trzeba instalować: `./mvnw` pobiera wersję
przypiętą w `.mvn/wrapper/maven-wrapper.properties` (na Windowsie `.\mvnw.cmd`).

| Cel | Polecenie (z katalogu `services/admin-api`) |
|---|---|
| Testy + pokrycie (bramka 80 % linii) | `./mvnw verify` → raport w `target/site/jacoco/index.html` |
| Aplikacja z bazą w kontenerze (bez instalowania Postgresa) | `./mvnw spring-boot:test-run` → http://localhost:8080 |
| Jak wyżej, z odświeżaniem szablonów bez restartu | `./mvnw spring-boot:test-run -Dspring-boot.run.profiles=local` |
| Pełny stos jak na EC2 (bez Caddy) | `cp .env.example .env && docker compose up --build` |

Health check: `GET /actuator/health` (oraz `/actuator/health/liveness`, `/readiness`).

## Układ pakietów

Bazowy pakiet `detector.admin`. Zależności tylko w kierunku `web → application ← (persistence, aws, pipeline)`.

| Pakiet | Zawartość | Właściciel |
|---|---|---|
| `detector.admin.web` | kontrolery, htmx, mapowanie błędów | P. Stangret |
| `detector.admin.application.port` / `.view` / `.fake` | porty, rekordy widoków, atrapy (profil `fake`) | P. Stangret (P03) |
| `detector.admin.persistence`, `.pipeline`, `.events`, `.maintenance` | encje, repozytoria, moduł danych i douczania | R. Rubaszek |
| `detector.admin.aws` | klienci AWS SDK, procedura wydania (ADR-0023) | M. Deszcz (M02) |
| `detector.admin.security` | Spring Security (M08) | M. Deszcz |

Szablony: `src/main/jte/`, prekompilowane w buildzie (`jte-maven-plugin`), więc błąd w szablonie przerywa `./mvnw verify`.

## Migracje

`src/main/resources/db/migration/V<n>__<opis>.sql`. Schemat tworzy wyłącznie Flyway (`ddl-auto: validate`).
Przyjętej migracji nie edytujemy — zmiana to nowa migracja.

## Konfiguracja

Połączenie z bazą wyłącznie ze zmiennych `DB_URL`, `DB_USER`, `DB_PASSWORD` (lokalnie `.env`, na EC2 parametry SSM).
Żadnych haseł w repo (AGENTS.md, zasada 2).
