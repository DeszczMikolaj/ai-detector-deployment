# ADR-0023: Jedna procedura wydania usługi oceny (CI i admin-api); Terraform nie publikuje wersji Lambdy

- **Status:** przyjęta
- **Data:** 2026-11-24
- **Dotyczy:** ADR-0004, ADR-0012, ADR-0017, ADR-0021; `scripts/deploy_inference.py`, `.github/workflows/deploy.yml`; projekt prototypu (etap IV): podrozdz. 6.4, tab. 17 i 28, U-21, U-22; WF-M-05, WF-M-06
- **Zastępuje częściowo:** konsekwencję ADR-0012 „promocja = nowa wersja + przełączenie aliasu” w zakresie tego, kto publikuje wersje

## Kontekst
Wersję funkcji Lambda wyznacza para: obraz (kod) i model (`MODEL_URI` z `MODEL_SHA256`). Obraz zmienia CI przy zmianie kodu, a model — admin-api przy promocji. Terraform publikował nową wersję przy każdym `apply`, a promocja zmienia `MODEL_URI` poza Terraformem, więc wdrożenie kodu z CI cofnęłoby promocję (U-21). Rollback wymaga ponadto, żeby obrazy i modele poprzednich championów istniały dłużej niż ich wersje Lambdy (U-22).

## Decyzja
1. **Terraform nie publikuje wersji funkcji** i nie zarządza aliasem `champion` (`ignore_changes`). Wersje powstają wyłącznie w **jednej procedurze wydania** z dwoma wywołującymi.
2. **Rodzaje wydania:**

| Rodzaj | Wywołujący | Obraz | Model |
|---|---|---|---|
| `code` | CI, po zmianie kodu | nowy | championa |
| `config` | CI, po zmianie konfiguracji przez Terraform | championa | championa |
| `promote` | admin-api (UC-A8) | championa | challengera |
| `rollback` | admin-api (UC-A9) | przełączenie aliasu na istniejącą wersję po teście dymnym | |

3. **Para championa jest zawsze odczytywana z aliasu** `champion`, nigdy z bieżącej konfiguracji funkcji ani ze stanu Terraformu.
4. **Kroki:** `CREATING_VERSION` (aktualizacja konfiguracji i `PublishVersion` z blokadą `RevisionId`) → `SMOKE_TEST` (rozgrzanie i test kontrolny bezpośrednio na wersji, z pominięciem bramy: ocena tekstu kontrolnego, odrzucenie pustego wejścia, oczekiwana wersja modelu) → `SWITCHING_ALIAS` (`UpdateAlias` z blokadą `RevisionId`) → `DONE`. Przerwanie na dowolnym kroku zostawia alias bez zmian.
5. **Dwie implementacje, jedna specyfikacja:** Python (`scripts/deploy_inference.py`, CI) i Java (`release-client` w admin-api). Specyfikacja i wspólne scenariusze testowe w `contracts/inference/`.
6. **Niezmienność elementów wydania (U-22):**
   - ECR: wydanie `code` dokłada obrazowi tag `champion-N`; reguła cyklu życia o najwyższym priorytecie zachowuje 10 ostatnich takich obrazów;
   - S3: polityka bucketa zabrania usuwania i zapisu bez `If-None-Match` w prefiksach `models/`, `datasets/`, `llm/`;
   - Lambda: `MODEL_SHA256` w konfiguracji wersji zamienia podmianę modelu w błąd inicjalizacji; wersji Lambdy nie usuwamy.
7. **Uzgadnianie (P7):** admin-api przy starcie porównuje alias z rejestrem modeli w bazie i zgłasza alarm przy niezgodności.

## Uzasadnienie
- Jedna procedura usuwa wyścig między wdrożeniem kodu i promocją modelu.
- Blokady `RevisionId` zapobiegają nadpisaniu równoległych zmian; test dymny na wersji chroni klientów przed niegotową wersją.
- Rollback to przełączenie aliasu na istniejącą wersję — szybki (cel ≤ 60 s) i bez budowania czegokolwiek.

## Konsekwencje / trade-offy
- Zmiana `deploy.yml` i Terraformu (usunięcie `publish = true`), testy procedury po obu stronach.
- Wersja nieużywana od kilku tygodni przechodzi w stan nieaktywny; pierwszy rollback do niej trwa dłużej — przed prezentacją wersję docelową rozgrzewamy ręcznie; czas rollbacku mierzymy.
- Rola EC2 admin-api dostaje uprawnienia procedury wydania wyłącznie na funkcji inference.

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| Terraform publikuje wersje, admin-api zmienia tylko alias | Wdrożenie kodu cofa promocję (U-21) |
| Model w obrazie (pierwotne ADR-0004) | Promocja wymaga budowania obrazu; zastąpione przez ADR-0012 |
| Osobne procedury w CI i admin-api | Rozjazd zachowań i testów |
