#!/usr/bin/env bash
# Podsumowanie zaplanowanego przebiegu web-smoke: wynik i to, czy poprzedni też był czerwony.
# Wejście: OUTCOME (wynik kroku testów), GH_TOKEN, GITHUB_REPOSITORY, GITHUB_RUN_ID, GITHUB_STEP_SUMMARY.
set -euo pipefail

if [ "$OUTCOME" = "success" ]; then
  echo "✅ Panel klienta działa." >> "$GITHUB_STEP_SUMMARY"
  exit 0
fi

# Krok testów pominięty: zawiodła instalacja albo pobranie przeglądarki, a panelu nikt nie sprawdził.
if [ "$OUTCOME" != "failure" ]; then
  echo "::warning title=Test dostępności się nie odbył::Błąd przygotowania (wynik kroku: $OUTCOME). Stan panelu nieznany."
  echo "⚠️ Test się nie odbył: błąd przygotowania. Stan panelu nieznany." >> "$GITHUB_STEP_SUMMARY"
  exit 0
fi

# Przerwane przebiegi nic nie mówią o panelu, więc szukamy ostatniego zakończonego.
previous=$(gh api "repos/$GITHUB_REPOSITORY/actions/workflows/web-smoke.yml/runs?event=schedule&status=completed&per_page=5" \
  --jq "[.workflow_runs[] | select(.id != $GITHUB_RUN_ID and .conclusion != \"cancelled\")][0].conclusion // \"none\"") || previous="unknown"

if [ "$previous" = "failure" ] || [ "$previous" = "timed_out" ]; then
  echo "::error title=Panel klienta niedostępny::Test dostępności nie przeszedł drugi raz z rzędu. Runbook: docs/runbooks/awarie.md"
  {
    echo "## 🔴 Drugi błąd z rzędu: panel klienta prawdopodobnie nie działa"
    echo
    echo "Poprzedni zaplanowany przebieg też był czerwony. Postępuj według \`docs/runbooks/awarie.md\`."
  } >> "$GITHUB_STEP_SUMMARY"
else
  echo "::warning title=Test dostępności nie przeszedł::Pierwszy błąd (poprzedni przebieg: $previous). Następna próba za 6 godzin."
  echo "⚠️ Pierwszy błąd (poprzedni przebieg: $previous). Może być chwilowy; następna próba za 6 godzin." >> "$GITHUB_STEP_SUMMARY"
fi
