#!/usr/bin/env bash
# Downloads the pinned Tailwind CSS standalone CLI into .cache/ and verifies its SHA-256.
# The checksums in scripts/tailwind.sha256 are copied from the official release
# (sha256sums.txt of tailwindlabs/tailwindcss). Prints the absolute path of the binary.
#
# Usage: bash scripts/tailwind.sh            -> prints path (downloads if needed)
#        TAILWIND_VERSION is fixed on purpose; bump it together with tailwind.sha256.
set -euo pipefail

TAILWIND_VERSION="v4.3.5"
PKG_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CACHE_DIR="${PKG_DIR}/.cache/tailwind-${TAILWIND_VERSION}"
SUMS_FILE="${PKG_DIR}/scripts/tailwind.sha256"

case "$(uname -s)-$(uname -m)" in
  Linux-x86_64)               asset="tailwindcss-linux-x64" ;;
  Linux-aarch64|Linux-arm64)  asset="tailwindcss-linux-arm64" ;;
  Darwin-arm64)               asset="tailwindcss-macos-arm64" ;;
  Darwin-x86_64)              asset="tailwindcss-macos-x64" ;;
  MINGW*-x86_64|MSYS*-x86_64|CYGWIN*-x86_64) asset="tailwindcss-windows-x64.exe" ;;
  *) echo "tailwind.sh: unsupported platform $(uname -s)-$(uname -m)" >&2; exit 1 ;;
esac

expected="$(awk -v a="$asset" '$2 == a { print $1 }' "$SUMS_FILE")"
if [[ -z "$expected" ]]; then
  echo "tailwind.sh: no checksum for ${asset} in ${SUMS_FILE}" >&2
  exit 1
fi

sha256_of() {
  if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | awk '{ print $1 }'
  else shasum -a 256 "$1" | awk '{ print $1 }'
  fi
}

# On Windows (Git Bash) print a mixed path (F:/...) that both bash and Node understand.
print_path() {
  if command -v cygpath >/dev/null 2>&1; then cygpath -m "$1"; else echo "$1"; fi
}

bin="${CACHE_DIR}/${asset}"
if [[ -f "$bin" && "$(sha256_of "$bin")" == "$expected" ]]; then
  print_path "$bin"
  exit 0
fi

mkdir -p "$CACHE_DIR"
url="https://github.com/tailwindlabs/tailwindcss/releases/download/${TAILWIND_VERSION}/${asset}"
tmp="${bin}.part"
echo "tailwind.sh: downloading ${url}" >&2
curl -fsSL --retry 3 --proto '=https' --tlsv1.2 -o "$tmp" "$url"

actual="$(sha256_of "$tmp")"
if [[ "$actual" != "$expected" ]]; then
  rm -f "$tmp"
  echo "tailwind.sh: SHA-256 mismatch for ${asset}: expected ${expected}, got ${actual}" >&2
  exit 1
fi
mv "$tmp" "$bin"
chmod +x "$bin"
print_path "$bin"
