#!/usr/bin/env bash
# Rebuilds fonts/*.woff2 (latin + latin-ext subsets) and fonts/OFL.txt from the official
# font releases, reproducibly. Works the same in Git Bash (Windows) and on Linux (CI).
#
#   bash scripts/subset-fonts.sh           # download, verify, subset into fonts/
#   bash scripts/subset-fonts.sh --check   # rebuild into .cache/ and compare with fonts/
#
# Inputs are pinned twice: release URL with version, and SHA-256 of each archive in
# fonts/SOURCES.md (lines "<sha256>  <file>"). The subsetter (fonttools + brotli) is
# installed into .cache/venv-fonts with pip --require-hashes from scripts/requirements-fonts.txt.
# Output checksums are also listed in fonts/SOURCES.md, so any drift fails loudly.
set -euo pipefail

MODE="${1:-build}"
PKG_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FONTS_DIR="${PKG_DIR}/fonts"
SOURCES_MD="${FONTS_DIR}/SOURCES.md"
CACHE_DIR="${PKG_DIR}/.cache"
SRC_DIR="${CACHE_DIR}/fonts-src"
TTF_DIR="${CACHE_DIR}/fonts-ttf"
VENV_DIR="${CACHE_DIR}/venv-fonts"

case "$MODE" in
  build)   OUT_DIR="$FONTS_DIR" ;;
  --check) OUT_DIR="${CACHE_DIR}/fonts-check" ;;
  *) echo "usage: $0 [--check]" >&2; exit 2 ;;
esac

# <archive>|<official release URL>
SOURCES=(
  "ibm-plex-sans.zip|https://github.com/IBM/plex/releases/download/%40ibm%2Fplex-sans%401.3.6/ibm-plex-sans.zip"
  "ibm-plex-mono.zip|https://github.com/IBM/plex/releases/download/%40ibm%2Fplex-mono%402.5.0/ibm-plex-mono.zip"
  "source-serif-4.005_Desktop.zip|https://github.com/adobe-fonts/source-serif/releases/download/4.005R/source-serif-4.005_Desktop.zip"
)

# <output woff2>|<archive>|<TTF inside the archive>
FONTS=(
  "ibm-plex-sans-400.woff2|ibm-plex-sans.zip|ibm-plex-sans/fonts/complete/ttf/IBMPlexSans-Regular.ttf"
  "ibm-plex-sans-600.woff2|ibm-plex-sans.zip|ibm-plex-sans/fonts/complete/ttf/IBMPlexSans-SemiBold.ttf"
  "ibm-plex-mono-400.woff2|ibm-plex-mono.zip|ibm-plex-mono/fonts/complete/ttf/IBMPlexMono-Regular.ttf"
  "ibm-plex-mono-500.woff2|ibm-plex-mono.zip|ibm-plex-mono/fonts/complete/ttf/IBMPlexMono-Medium.ttf"
  "source-serif-4-400.woff2|source-serif-4.005_Desktop.zip|source-serif-4.005_Desktop/TTF/SourceSerif4-Regular.ttf"
  "source-serif-4-600.woff2|source-serif-4.005_Desktop.zip|source-serif-4.005_Desktop/TTF/SourceSerif4-Semibold.ttf"
)

# <archive>|<license file inside the archive> (Plex Sans and Plex Mono ship the same text)
LICENSES=(
  "ibm-plex-sans.zip|ibm-plex-sans/LICENSE.txt"
  "source-serif-4.005_Desktop.zip|source-serif-4.005_Desktop/LICENSE.md"
)

# Google Fonts "latin" + "latin-ext" ranges, plus arrows, <= >= and the status symbols
# used by the UI (fonttools skips code points the font does not have).
UNICODES="U+0000-00FF,U+0131,U+0152-0153,U+02BB-02BC,U+02C6,U+02DA,U+02DC,U+0304,U+0308,U+0329,\
U+2000-206F,U+20AC,U+2122,U+2191,U+2193,U+2212,U+2215,U+FEFF,U+FFFD,\
U+0100-02BA,U+02BD-02C5,U+02C7-02CC,U+02CE-02D7,U+02DD-02FF,U+1D00-1DBF,U+1E00-1E9F,\
U+1EF2-1EFF,U+2020,U+20A0-20AB,U+20AD-20C0,U+2113,U+2C60-2C7F,U+A720-A7FF,\
U+2190-2193,U+2264-2265,U+25CB,U+25CF,U+26A0,U+2713,U+2717"

die() { echo "subset-fonts.sh: $*" >&2; exit 1; }

sha256_of() {
  if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | awk '{ print $1 }'
  else shasum -a 256 "$1" | awk '{ print $1 }'
  fi
}

# Expected checksum of a file name, read from SOURCES.md ("<64 hex>  <name>").
expected_sum() {
  awk -v f="$1" '$1 ~ /^[0-9a-f]{64}$/ && $2 == f { print $1 }' "$SOURCES_MD" | tr -d '\r'
}

# --- Python venv with hash-pinned fonttools ----------------------------------------------
if [[ "$(uname -s)" == MINGW* || "$(uname -s)" == MSYS* ]]; then
  BASE_PY=(py -3); VENV_PY="${VENV_DIR}/Scripts/python.exe"
else
  BASE_PY=(python3); VENV_PY="${VENV_DIR}/bin/python"
fi

if [[ ! -x "$VENV_PY" ]]; then
  echo "subset-fonts.sh: creating ${VENV_DIR}" >&2
  "${BASE_PY[@]}" -m venv "$VENV_DIR"
fi
"$VENV_PY" -m pip install --quiet --disable-pip-version-check --no-deps --require-hashes \
  -r "${PKG_DIR}/scripts/requirements-fonts.txt"

# --- Download and verify archives --------------------------------------------------------
mkdir -p "$SRC_DIR"
for entry in "${SOURCES[@]}"; do
  IFS="|" read -r file url <<<"$entry"
  expected="$(expected_sum "$file")"
  [[ -n "$expected" ]] || die "no SHA-256 for ${file} in ${SOURCES_MD}"
  if [[ ! -f "${SRC_DIR}/${file}" || "$(sha256_of "${SRC_DIR}/${file}")" != "$expected" ]]; then
    echo "subset-fonts.sh: downloading ${url}" >&2
    curl -fsSL --retry 3 --proto '=https' --tlsv1.2 -o "${SRC_DIR}/${file}.part" "$url"
    mv "${SRC_DIR}/${file}.part" "${SRC_DIR}/${file}"
  fi
  actual="$(sha256_of "${SRC_DIR}/${file}")"
  [[ "$actual" == "$expected" ]] || die "SHA-256 mismatch for ${file}: expected ${expected}, got ${actual}"
done

# --- Subset -------------------------------------------------------------------------------
rm -rf "$TTF_DIR"
mkdir -p "$TTF_DIR" "$OUT_DIR"
for entry in "${FONTS[@]}"; do
  IFS="|" read -r out zip member <<<"$entry"
  unzip -q -o -j "${SRC_DIR}/${zip}" "$member" -d "$TTF_DIR"
  # Default hinting is kept: TrueType hints help Windows rendering at UI sizes (12-16 px).
  "$VENV_PY" -I -m fontTools.subset "${TTF_DIR}/$(basename "$member")" \
    --output-file="${OUT_DIR}/${out}" \
    --flavor=woff2 \
    --unicodes="$UNICODES" \
    --layout-features+=tnum,lnum,case \
    --drop-tables+=meta
done

# --- License (verbatim texts from the archives) -------------------------------------------
{
  echo "Fonts in this directory are subsets of the fonts listed in SOURCES.md."
  echo "They are licensed under the SIL Open Font License, Version 1.1; original license texts follow."
  for entry in "${LICENSES[@]}"; do
    IFS="|" read -r zip member <<<"$entry"
    printf '\n===== %s (%s) =====\n\n' "$member" "$zip"
    unzip -p "${SRC_DIR}/${zip}" "$member" | tr -d '\r'
  done
} >"${OUT_DIR}/OFL.txt"

# --- Verify outputs ----------------------------------------------------------------------
status=0
missing_sums=()
for entry in "${FONTS[@]}"; do
  out="${entry%%|*}"
  actual="$(sha256_of "${OUT_DIR}/${out}")"
  expected="$(expected_sum "$out")"
  if [[ -z "$expected" ]]; then
    missing_sums+=("${actual}  ${out}")
  elif [[ "$actual" != "$expected" ]]; then
    echo "subset-fonts.sh: ${out} differs from SOURCES.md (expected ${expected}, got ${actual})" >&2
    status=1
  fi
done

if ((${#missing_sums[@]})); then
  echo "subset-fonts.sh: add these output checksums to ${SOURCES_MD}:" >&2
  printf '%s\n' "${missing_sums[@]}" >&2
  status=1
fi

if [[ "$MODE" == "--check" ]] && ! cmp -s "${OUT_DIR}/OFL.txt" "${FONTS_DIR}/OFL.txt"; then
  echo "subset-fonts.sh: fonts/OFL.txt differs from the rebuilt license file" >&2
  status=1
fi

total=$(cat "${OUT_DIR}"/*.woff2 | wc -c)
echo "subset-fonts.sh: $(ls "${OUT_DIR}"/*.woff2 | wc -l) files, $((total / 1024)) KB total (target < 300 KB)"
((total < 300 * 1024)) || { echo "subset-fonts.sh: over the 300 KB size target" >&2; status=1; }
exit "$status"
