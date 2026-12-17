#!/usr/bin/env bash
# Builds the admin panel CSS locally (without Node.js) and copies it to src/main/resources/static/assets/admin.css,
# the same way the "css" stage of the Dockerfile does. The output is git-ignored; run it again after changing
# JTE templates or packages/design-system. The self-hosted fonts referenced by the CSS (./fonts/*.woff2) are copied too.
# Works in Git Bash on Windows, Linux and macOS.
#
# Usage (from anywhere): bash services/admin-api/scripts/sync-admin-css.sh
set -euo pipefail

SERVICE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DS_DIR="$(cd "${SERVICE_DIR}/../../packages/design-system" && pwd)"
OUT="${SERVICE_DIR}/src/main/resources/static/assets/admin.css"
BUDGET_BYTES=25600

tailwind="$(bash "${DS_DIR}/scripts/tailwind.sh" | tail -n 1)"
mkdir -p "$(dirname "$OUT")"
(cd "$DS_DIR" && "$tailwind" --input src/admin.css --output "$OUT" --minify)

rm -rf "$(dirname "$OUT")/fonts"
mkdir -p "$(dirname "$OUT")/fonts"
cp "${DS_DIR}"/fonts/*.woff2 "${DS_DIR}/fonts/OFL.txt" "$(dirname "$OUT")/fonts/"

size="$(gzip -9c "$OUT" | wc -c | tr -d ' ')"
echo "sync-admin-css: ${OUT} (${size} B gzip, budget ${BUDGET_BYTES} B)"
if (( size > BUDGET_BYTES )); then
  echo "sync-admin-css: CSS budget exceeded" >&2
  exit 1
fi
