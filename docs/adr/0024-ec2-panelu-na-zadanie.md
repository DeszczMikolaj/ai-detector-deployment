# ADR-0024: EC2 panelu administratora (t3.medium) uruchamiane na żądanie

- **Status:** przyjęta
- **Data:** 2026-11-24
- **Dotyczy:** ADR-0005, ADR-0008, ADR-0011, ADR-0013, ADR-0022; projekt prototypu (etap IV): podrozdz. 6.6, tab. 19, U-23, U-28, U-29, U-32, U-34; WN-09, WN-16
- **Zastępuje częściowo:** ADR-0005 w zakresie typu instancji (t3.small → t3.medium) i trybu pracy (ciągła → na żądanie); zamyka punkt backlogu „pomiar pamięci Spring Boot + Postgres na t3.small”

## Kontekst
Budżet WN-16 to 100 USD łącznie na projekt. Spring Boot obok PostgreSQL wymaga ok. 4 GB RAM (t3.medium). Instancja działająca cały czas kosztowałaby ok. 39 USD miesięcznie (t3.medium) i przekroczyła budżet do końca semestru (U-23). Ścieżka klienta nie zależy od EC2 (ADR-0022), a panel administratora jest potrzebny tylko na czas pracy, douczania i prezentacji.

## Decyzja
1. **Jedna instancja EC2 t3.medium** z Docker Compose (Caddy, admin-api, PostgreSQL 16), **domyślnie zatrzymana**, uruchamiana na żądanie.
2. **Start:** workflow `admin-start.yml` w GitHub Actions (rola OIDC z uprawnieniem tylko do `ec2:StartInstances` tej instancji). Strona błędu Cloudflare przy zatrzymanej instancji podaje link do workflow (U-32).
3. **Zatrzymanie w dwóch krokach (U-29):** o 20:00 admin-api zatrzymuje instancję tylko wtedy, gdy nie trwa żadne uruchomienie douczania ani promocja (inaczej ponawia co 30 min); reguła EventBridge o 02:00 zatrzymuje ją bezwarunkowo jako bezpiecznik kosztu.
4. **Po starcie:** admin-api najpierw odbiera zaległe zdarzenia z SQS i uzgadnia stan zadań z AWS Batch, potem włącza limity czasu i zadania okresowe (retencja logów, agregaty), które nadrabiają zaległości. Czas postoju nie liczy się do limitu 8 h uruchomienia.
5. **Wejście:** proxy Cloudflare (`admin.<domena>`) z certyfikatem Origin CA w Caddy; grupa zabezpieczeń przyjmuje ruch 443 tylko z adresów Cloudflare; Elastic IP dla stałego adresu źródłowego; dostęp administracyjny przez SSM Session Manager, bez SSH.
6. **Dane:** PostgreSQL na osobnym wolumenie EBS chronionym przed usunięciem; kopie `pg_dump` w `backups/` w S3 z wygasaniem po 30 dniach (U-28).
7. **Runbook:** start instancji co najmniej raz w tygodniu (kolejki SQS przechowują zdarzenia 14 dni, U-34).

## Uzasadnienie
- Koszt ok. 17 USD miesięcznie przy ok. 260 h pracy (tab. 19 etapu IV) zamiast ok. 39 USD.
- Ścieżka klienta (Worker → API Gateway → Lambda) działa niezależnie od stanu instancji.
- Dwustopniowe zatrzymanie nie przerywa douczania, a bezpiecznik o 02:00 chroni budżet przy błędzie.

## Konsekwencje / trade-offy
- Panel administratora nie jest dostępny bez uruchomienia instancji (ok. 1–2 min startu); demonstracja wymaga startu przed zajęciami.
- Elastic IP kosztuje także przy zatrzymanej instancji (ok. 3,7 USD miesięcznie).
- Zadania okresowe muszą być idempotentne i nadrabiać zaległości.
- Terraform: EC2, EBS, Elastic IP, rola instancji z minimalnymi uprawnieniami (SubmitJob / TerminateJob na kolejkach projektu, SQS, wybrane prefiksy S3, procedura wydania na funkcji inference), reguła EventBridge 02:00, cykl życia `backups/`.

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| EC2 działające cały czas | Przekracza budżet WN-16 |
| t3.small | Za mało pamięci dla Spring Boot obok PostgreSQL |
| RDS zamiast PostgreSQL w kontenerze | Wyższy koszt stały; jedna instancja wystarcza dla prototypu |
| Zatrzymanie tylko przez EventBridge o stałej porze | Przerywa trwające douczanie i promocję |
