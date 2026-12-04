# ADR-0025: Procedura wydania usługi oceny — jedna implementacja w admin-api

- **Status:** przyjęta
- **Data:** 2026-12-04
- **Dotyczy:** ADR-0023, ADR-0024; `scripts/deploy_inference.py`, `.github/workflows/deploy.yml`, `release-client` w admin-api; issues #36, #37, #51
- **Zastępuje częściowo:** ADR-0023, pkt 5 („Dwie implementacje, jedna specyfikacja”). Pozostałe punkty ADR-0023 obowiązują bez zmian.

## Kontekst
ADR-0023 zakłada jedną procedurę wydania (`code`, `config`, `promote`, `rollback`) z dwiema implementacjami: Python (`scripts/deploy_inference.py`, CI) i Java (`release-client` w admin-api), utrzymywanymi w zgodzie przez wspólne scenariusze testowe w `contracts/inference/`. Dwie implementacje tej samej procedury podwajają kod, testy i ryzyko rozjazdu zachowań, a zespół ma ograniczony czas do kamienia milowego etapu V.

## Decyzja
1. **Procedurę wydania implementuje wyłącznie admin-api** (`release-client`, issue #36) — wszystkie rodzaje: `code`, `config`, `promote`, `rollback`. Kroki i blokady `RevisionId` jak w ADR-0023, pkt 4.
2. **`scripts/deploy_inference.py` jest narzędziem przejściowym:** do czasu wdrożenia #36 wykonuje z CI wydania `code` i `config` (issue #51). Po #36 tryb `--image-tag` jest usuwany ze skryptu i z `deploy.yml`, a CI tylko buduje i wypycha obraz.
3. **Bez wspólnych scenariuszy testowych Python–Java.** Testy procedury mają tylko admin-api (atrapa Lambda API: udane wydanie, konflikt `RevisionId`, nieudany test dymny, rollback). Skrypt zachowuje swoje dotychczasowe testy, nowych nie dostaje.
4. **Otwarte:** czy po #36 zostaje w skrypcie tryb `--version N` jako awaryjny rollback na wypadek niedostępnego admin-api. Decyzja przy zamykaniu #36.

## Uzasadnienie
- Jedna implementacja eliminuje rozjazd zachowań, który ADR-0023 zamierzał kontrolować testami — bez kosztu tych testów.
- Procedura i tak musi istnieć w admin-api (promocja i rollback modelu, UC-A8, UC-A9); wydania kodu to ten sam przepływ z innym obrazem.
- Skrypt Pythona już działa w CI, więc wdrożenia kodu nie są blokowane do czasu #36.

## Konsekwencje / trade-offy
- Po #36 wydanie kodu wymaga działającego EC2 panelu, które jest wyłączane na noc (ADR-0024). Na skalę projektu akceptowalne; wydanie wykonuje administrator z panelu.
- Bez awaryjnej ścieżki (pkt 4) awaria EC2 lub admin-api blokuje także rollback usługi oceny.
- Do czasu #36 w repo istnieją dwie ścieżki wydania; skrypt jest oznaczony jako przejściowy w kodzie i w dokumentacji (`envs/dev/README.md`, AGENTS.md).

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| Dwie implementacje ze wspólnymi scenariuszami (ADR-0023, pkt 5) | Podwójny kod i testy przy ograniczonym czasie zespołu |
| Jedyna implementacja w Pythonie (CI), admin-api wywołuje workflow | Promocja z panelu zależałaby od GitHub Actions; procedura poza bazą i audytem admin-api |
| CI wywołuje endpoint admin-api od razu | CI zależy od EC2 (ADR-0024) już teraz, zanim powstanie `release-client` |
