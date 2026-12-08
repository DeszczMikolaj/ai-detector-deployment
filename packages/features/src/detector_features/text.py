"""Normalizacja tekstu, SHA-256 i kubełek podziału — implementacja referencyjna w Pythonie.

Reguła: `contracts/text/normalization.v1.md`. Wektory testowe: `contracts/text/vectors.v1.json`;
ta sama reguła w Javie (admin-api) musi je odtwarzać bit w bit (U-27, ADR-0026).

Moduł nie zależy od spaCy ani numpy, więc nadaje się do skryptów importu i workerów.
"""

from __future__ import annotations

import hashlib
import re
import unicodedata

NORMALIZATION_VERSION = "1"
SPLIT_SALT = "split-v1"

# Znaki obcinane na początku i końcu tekstu: właściwość Unicode White_Space oraz U+FEFF.
# Lista jest jawna, bo str.strip() w Pythonie i String.strip() w Javie obcinają różne znaki
# (np. Python obcina U+001C–U+001F, Java nie obcina U+00A0, U+2007 i U+202F).
# Wszystkie znaki zapisane sekwencjami \uXXXX: niewidoczne literały łatwo zgubić przy edycji (test w test_text.py).
TRIM_CHARS = frozenset(
    "\u0009\u000a\u000b\u000c\u000d"  # U+0009–U+000D
    "\u0020\u0085\u00a0\u1680"
    "\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200a"  # U+2000–U+200A
    "\u2028\u2029\u202f\u205f\u3000"
    "\ufeff"
)

_HEX64 = re.compile(r"[0-9a-f]{64}")


class TextNormalizationError(ValueError):
    """Tekstu nie da się znormalizować; `code` to kod błędu z reguły normalizacji."""

    def __init__(self, code: str, message: str) -> None:
        super().__init__(message)
        self.code = code


def normalize_text(text: str) -> str:
    """Zwraca tekst znormalizowany według reguły v1: LF, NFC, obcięcie znaków białych na brzegach."""
    if any(0xD800 <= ord(ch) <= 0xDFFF for ch in text):
        # W str Pythona para zastępcza nie występuje, więc każdy taki punkt kodowy jest osierocony.
        raise TextNormalizationError("UNPAIRED_SURROGATE", "tekst zawiera osierocony surogat UTF-16")
    text = text.replace("\r\n", "\n").replace("\r", "\n")
    text = unicodedata.normalize("NFC", text)
    start, end = 0, len(text)
    while start < end and text[start] in TRIM_CHARS:
        start += 1
    while end > start and text[end - 1] in TRIM_CHARS:
        end -= 1
    text = text[start:end]
    if not text:
        raise TextNormalizationError("EMPTY_AFTER_NORMALIZATION", "tekst jest pusty po normalizacji")
    return text


def sha256_hex(normalized: str) -> str:
    """SHA-256 bajtów UTF-8 tekstu już znormalizowanego, szesnastkowo małymi literami."""
    return hashlib.sha256(normalized.encode("utf-8")).hexdigest()


def text_sha256(text: str) -> str:
    """Normalizuje tekst i zwraca jego `text_sha256`."""
    return sha256_hex(normalize_text(text))


def char_count(normalized: str) -> int:
    """Liczba punktów kodowych Unicode, czyli len() w Pythonie i codePointCount() w Javie."""
    return len(normalized)


def split_bucket(group_key: str) -> int:
    """Kubełek podziału 0–99 dla klucza grupy, czyli `text_sha256` jej próbki ludzkiej (ADR-0026)."""
    if not _HEX64.fullmatch(group_key):
        raise ValueError("klucz grupy musi mieć 64 znaki szesnastkowe zapisane małymi literami")
    digest = hashlib.sha256(f"{SPLIT_SALT}:{group_key}".encode("utf-8")).digest()
    return int.from_bytes(digest[:8], "big") % 100
