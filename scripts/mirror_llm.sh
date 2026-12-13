#!/usr/bin/env bash
# Lustro wag lokalnego LLM w S3 (ADR-0014, #44). Uruchamiać w AWS CloudShell w eu-north-1 (szybki transfer
# HF → S3 bez pobierania na komputer), z uprawnieniami do zapisu w buckecie artefaktów.
#
#   git clone https://github.com/DeszczMikolaj/ai-detector-deployment && cd ai-detector-deployment
#   bash scripts/mirror_llm.sh Qwen/Qwen3-8B-GGUF Q4_K_M qwen3-8b Apache-2.0
#
# Kroki:
#   1. rewizja (commit) repozytorium HF i plik GGUF danej kwantyzacji z API HF; oczekiwany SHA-256 z LFS,
#   2. cel llm/<model>/<kwantyzacja>/ musi być pusty — lustra nie nadpisujemy (prefiks llm/ chroni przed
#      usunięciem polityka bucketa, więc błędny plik zostałby tam na stałe),
#   3. strumień HF → S3 do prefiksu tymczasowego tmp/ z liczeniem SHA-256 po drodze (bez zapisu na dysk),
#   4. dopiero gdy SHA-256 zgadza się z LFS: kopia po stronie S3 do llm/… i manifest.json; usunięcie tmp/.
set -euo pipefail

REPO="${1:?repozytorium HF, np. Qwen/Qwen3-8B-GGUF}"
QUANT="${2:?kwantyzacja, np. Q4_K_M}"
MODEL="${3:?nazwa w lustrze, np. qwen3-8b}"
LICENSE="${4:?licencja modelu (sprawdzona ręcznie), np. Apache-2.0}"
BUCKET="${BUCKET:-ai-text-detector-artifacts-366366122547-eu-north-1}"

TARGET="llm/${MODEL}/${QUANT}"
STAGING="tmp/llm-upload/${MODEL}-${QUANT}-$(date +%s)"

echo "1/4 Rewizja i plik w ${REPO}"
work=$(mktemp -d)
curl -fsSL "https://huggingface.co/api/models/${REPO}" > "$work/info.json"
read -r REVISION FILE < <(python3 -c '
import json, sys
quant = sys.argv[1]
d = json.load(open(sys.argv[2]))
files = [s["rfilename"] for s in d["siblings"] if s["rfilename"].endswith(".gguf") and quant in s["rfilename"]]
if len(files) != 1:
    sys.exit(f"Oczekiwano jednego pliku GGUF z {quant}, jest: {files}")
print(d["sha"], files[0])
' "$QUANT" "$work/info.json")
curl -fsSL "https://huggingface.co/api/models/${REPO}/tree/${REVISION}" > "$work/tree.json"
read -r EXPECTED_SHA SIZE < <(python3 -c '
import json, sys
entry = next(e for e in json.load(open(sys.argv[2])) if e["path"] == sys.argv[1])
print(entry["lfs"]["oid"], entry["lfs"]["size"])
' "$FILE" "$work/tree.json")
echo "    rewizja ${REVISION}, plik ${FILE}, ${SIZE} B, SHA-256 (LFS) ${EXPECTED_SHA}"

echo "2/4 Cel s3://${BUCKET}/${TARGET}/ musi być pusty"
# KeyCount bywa „None” przy pustym wyniku (stronicowanie CLI) — liczymy elementy listy wprost.
count=$(aws s3api list-objects-v2 --bucket "$BUCKET" --prefix "${TARGET}/" --max-keys 1 \
          --query 'length(Contents || `[]`)' --output text)
if [ "$count" != "0" ]; then
  echo "BŁĄD: ${TARGET}/ zawiera już ${count} obiekt(y) — lustra nie nadpisujemy." >&2
  exit 1
fi

echo "3/4 Strumień HF → s3://${BUCKET}/${STAGING}/model.gguf (SHA-256 po drodze)"
sha_file="$work/sha256"
curl -fsSL "https://huggingface.co/${REPO}/resolve/${REVISION}/${FILE}" \
  | tee >(sha256sum | cut -d' ' -f1 > "$sha_file") \
  | aws s3 cp - "s3://${BUCKET}/${STAGING}/model.gguf" --expected-size "$SIZE" --only-show-errors
# Proces liczący skrót (tee >(…)) kończy się chwilę po zamknięciu strumienia.
for _ in $(seq 1 30); do [ -s "$sha_file" ] && break; sleep 1; done
ACTUAL_SHA=$(cat "$sha_file")
if [ "$ACTUAL_SHA" != "$EXPECTED_SHA" ]; then
  echo "BŁĄD: SHA-256 ${ACTUAL_SHA} ≠ oczekiwany ${EXPECTED_SHA}. Plik zostaje w ${STAGING}/ do wyjaśnienia." >&2
  exit 1
fi
echo "    SHA-256 zgodny"

echo "4/4 Kopia do s3://${BUCKET}/${TARGET}/ i manifest"
aws s3 cp "s3://${BUCKET}/${STAGING}/model.gguf" "s3://${BUCKET}/${TARGET}/model.gguf" --only-show-errors
python3 - > "$work/manifest.json" <<PY
import json
print(json.dumps({
    "schema_version": "1.0",
    "model": "${MODEL}",
    "quantization": "${QUANT}",
    "runtime": "llama.cpp",
    "source": {"repository": "${REPO}", "revision": "${REVISION}", "file": "${FILE}",
               "url": "https://huggingface.co/${REPO}/resolve/${REVISION}/${FILE}"},
    "weights": {"key": "${TARGET}/model.gguf", "sha256": "${ACTUAL_SHA}", "size_bytes": ${SIZE}},
    "license": "${LICENSE}",
    "mirrored_at": "$(date -u +%Y-%m-%dT%H:%M:%SZ)",
}, indent=2))
PY
aws s3 cp "$work/manifest.json" "s3://${BUCKET}/${TARGET}/manifest.json" --content-type application/json --only-show-errors
aws s3 rm "s3://${BUCKET}/${STAGING}/model.gguf" --only-show-errors
cat "$work/manifest.json"
echo "Gotowe: s3://${BUCKET}/${TARGET}/"
