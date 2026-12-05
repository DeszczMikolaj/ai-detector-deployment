# Spike: pamięć panelu administratora na t3.medium

- **Data:** 2026-12-05
- **Wykonał:** Mikołaj Deszcz (z pomocą Claude)
- **Dotyczy:** ADR-0024 (EC2 na żądanie, t3.medium), ADR-0005 (PostgreSQL w kontenerze), etap IV rozdz. 7.9, issue #45
- **Kod:** `infra/terraform/envs/dev/admin_ec2.tf`, `services/admin-api/deploy/docker-compose.ec2.yml`

## Pytanie
Czy admin-api (JVM), PostgreSQL 16 i Caddy mieszczą się razem w 4 GB RAM t3.medium bez swapu, i czy limity
pamięci kontenerów oraz `shared_buffers` są dobrane bezpiecznie?

## Warunki pomiaru
- Instancja `i-0c79487b88f9e3e8b`, t3.medium (2 vCPU, 4 GB, w systemie 3835 MB), Amazon Linux 2023, **bez swapu**.
- Obraz admin-api `4f897c2` (Spring Boot 4.1, Java 21, `-XX:MaxRAMPercentage=60`), `postgres:16.16`, `caddy:2.11`.
- Limity: api 1800 MB, db 1 GB, caddy 128 MB. PostgreSQL: `shared_buffers=256MB`, `effective_cache_size=2GB`,
  `work_mem=8MB`, `maintenance_work_mem=64MB`, `max_connections=30`.
- **Stan bez ruchu:** 7 minut po starcie, migracje Flyway wykonane, pusta baza, jedno zapytanie `/actuator/health`.
- Polecenia: `free -m`, `docker stats --no-stream` (sesja SSM).

## Wyniki

| Kontener | Zużycie | Limit | % limitu |
|---|---|---|---|
| api | 288 MB | 1758 MB | 16 % |
| db | 58 MB | 1024 MB | 6 % |
| caddy | 10 MB | 128 MB | 8 % |

| System | MB |
|---|---|
| Zajęte (`used`) | 707 |
| Bufory i cache | 1932 |
| **Dostępne (`available`)** | **2817** |

Health: `UP`; `championAlias` odczytał alias Lambdy (wersja 9) — rola instancji i IMDSv2 z limitem przeskoków 2
działają z kontenera.

## Wnioski
1. **Najgorszy przypadek mieści się w pamięci.** Sterta JVM do ok. 1,05 GB (60 % limitu 1,76 GB) plus narzut JVM
   (metaspace, wątki, bufory) — razem do limitu kontenera; baza do 1 GB; system i Docker ok. 0,5 GB. Suma ok.
   3,3 GB przy 3,8 GB w systemie. Limity kontenerów chronią przed sytuacją, w której jeden proces zabiera pamięć
   reszcie: przekroczenie kończy tylko ten kontener (`restart: unless-stopped`, JVM z `ExitOnOutOfMemoryError`).
2. **`shared_buffers=256MB` zostaje.** Etap IV ma tu sprzeczność: rozdz. 7.9 podaje 512MB, rys. 26 — 256MB.
   512MB też by się zmieściło, ale przy obecnym rozmiarze bazy (dziesiątki MB, docelowo pojedyncze GB) nie daje
   zysku, a zmniejsza zapas na pracę JVM. Wracamy do tematu, gdy baza przekroczy ok. 1 GB.
3. **Swap nie jest potrzebny** przy obecnym zapasie. Gdyby pomiar pod obciążeniem pokazał < 500 MB dostępnej
   pamięci, pierwszym krokiem jest plik swap 1–2 GB, a dopiero potem większa instancja (koszt, ADR-0024).

## Ograniczenia i powtórka
To pomiar bez ruchu. Powtórzyć przy pierwszym pełnym uruchomieniu pipeline'u (M09): ingest wyników GENERATE i
EXTRACT, eksport `features.csv`, równocześnie panel w użyciu. Te same polecenia, dodatkowo
`docker stats` w trakcie ingestu i `SELECT pg_size_pretty(pg_database_size('detector'))`.
