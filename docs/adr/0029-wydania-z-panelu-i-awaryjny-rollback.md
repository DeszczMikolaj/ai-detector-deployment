# ADR-0029: Wydania kodu i konfiguracji z panelu; skrypt tylko jako awaryjny rollback

- **Status:** proponowana
- **Data:** 2026-12-18
- **Dotyczy:** ADR-0023, ADR-0024, ADR-0025; `scripts/deploy_inference.py`, `.github/workflows/deploy.yml`, admin-api (`LambdaReleaseClient`, strona **Wydania**); issue #57
- **Rozstrzyga:** ADR-0025, pkt 4 (otwarte: czy po #36 zostaje w skrypcie `--version N`). Pozostałe punkty ADR-0025 obowiązują bez zmian.

## Kontekst
ADR-0025 przenosi całą procedurę wydania do admin-api i zostawia dwa pytania: kto uruchamia wydania `code` i `config` po usunięciu trybu `--image-tag` z CI oraz czy skrypt zachowuje tryb `--version N` jako awaryjny rollback. Issue #57 dopuszcza dwóch wywołujących: akcję w panelu albo endpoint admin-api dla CI.

Endpoint dla CI wymagałby od GitHub Actions uruchomienia zatrzymanego na noc EC2 (ADR-0024), przejścia przez bramę Cloudflare (ADR-0027) i osobnego konta maszynowego z uwierzytelnianiem spoza sesji Spring Security (M08). Bez ścieżki awaryjnej awaria EC2 albo admin-api blokuje też rollback usługi oceny (ADR-0025, konsekwencje).

## Decyzja
1. **Wydania `code` i `config` uruchamia administrator w panelu** (strona **Wydania**, `/admin/releases`). CI buduje i wypycha obraz oraz stosuje Terraform, a w podsumowaniu wdrożenia wskazuje, co czeka na wydanie (tag obrazu albo zmiana konfiguracji funkcji). Endpointu dla CI nie ma.
2. **Wydanie `code`** = obraz `<repozytorium championa>:<tag>` (tag sprawdzony w ECR; tagi są niezmienne) + model championa. **Wydanie `config`** = obraz i model championa z bieżącą konfiguracją `$LATEST`. Oba przez tę samą procedurę co `promote` (ADR-0023, pkt 4).
3. **Stan wydań jest w bazie** (`ml.inference_release`): jedno wydanie RUNNING naraz (unikalny indeks), wpisy w dzienniku audytu, wydania przerwane restartem zamykane przy starcie. Trwające wydanie blokuje wieczorne zatrzymanie instancji (U-29).
4. **`scripts/deploy_inference.py` zostaje wyłącznie z trybem `--version N`** — awaryjny rollback (test dymny → alias → tag `champion-N`), gdy panel nie działa. Skrypt nie publikuje wersji ani nie zmienia obrazu i konfiguracji; uruchamia go człowiek lokalnie, nie CI.

## Uzasadnienie
- Panel działa już za logowaniem M08 i bramą Cloudflare, ma audyt i zakłada operatora — tak samo wydawana jest promocja modelu (UC-A8). Wydanie z panelu nie dokłada poświadczeń maszynowych ani nowej powierzchni ataku.
- Koszt opcji A to jedno kliknięcie po merge'u; endpoint dla CI to praca nad dostępnością EC2 i uwierzytelnianiem nieproporcjonalna do skali projektu.
- `--version N` nie publikuje niczego i ma istniejące testy; jego utrzymanie kosztuje niewiele, a usuwa pojedynczy punkt awarii dla najważniejszej operacji naprawczej.

## Konsekwencje / trade-offy
- Nowy kod usługi oceny trafia do klientów dopiero po wydaniu w panelu, a nie automatycznie po merge'u. Podsumowanie `deploy.yml` przypomina o tym.
- Zmiana konfiguracji funkcji w Terraform (`$LATEST`) też wymaga wydania w panelu; do tego czasu champion działa na poprzedniej konfiguracji.
- Na nowym środowisku od zera Terraform nie ustawia `MODEL_SHA256`, a usługa oceny bez niego nie startuje — przed pierwszym wydaniem trzeba go wpisać ręcznie (`infra/terraform/envs/dev/README.md`, krok 4). Wcześniej robił to tryb `--image-tag`.
- Rola CI w AWS zachowuje uprawnienia do publikacji wersji i przełączania aliasu (stos `ci` stosuje człowiek); ich zawężenie to osobna zmiana.

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| Endpoint admin-api wywoływany przez CI | CI musiałoby uruchamiać EC2, przechodzić przez bramę Cloudflare i mieć konto maszynowe — dużo pracy i nowa powierzchnia ataku dla oszczędności jednego kliknięcia |
| Usunięcie skryptu w całości | Awaria EC2 albo admin-api blokowałaby rollback usługi oceny |
| Zachowanie `--image-tag` w CI obok panelu | Dwie ścieżki wydania — wprost sprzeczne z ADR-0025, pkt 1–2 |
