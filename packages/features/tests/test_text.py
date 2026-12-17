"""Implementacja referencyjna normalizacji tekstu i kubełka podziału względem wspólnych wektorów.

Wektory: contracts/text/vectors.v1.json (reguła: contracts/text/normalization.v1.md, ADR-0026).
"""

from __future__ import annotations

import json
import unicodedata
from pathlib import Path

import pytest

import detector_features.text as text_module
from detector_features.text import (
    NORMALIZATION_VERSION,
    SPLIT_SALT,
    TRIM_CHARS,
    TextNormalizationError,
    char_count,
    normalize_text,
    sha256_hex,
    split_bucket,
    text_sha256,
)

VECTORS_PATH = Path(__file__).resolve().parents[3] / "contracts" / "text" / "vectors.v1.json"
VECTORS = json.loads(VECTORS_PATH.read_text(encoding="utf-8"))


def _ids(cases: list[dict]) -> list[str]:
    return [c["id"] for c in cases]


def test_vectors_match_module_version() -> None:
    assert VECTORS["normalization_version"] == NORMALIZATION_VERSION
    assert VECTORS["split_salt"] == SPLIT_SALT


@pytest.mark.parametrize("case", VECTORS["normalization"], ids=_ids(VECTORS["normalization"]))
def test_normalization_vector(case: dict) -> None:
    if "error" in case:
        with pytest.raises(TextNormalizationError) as exc:
            normalize_text(case["input"])
        assert exc.value.code == case["error"]
        return
    normalized = normalize_text(case["input"])
    assert normalized == case["normalized"]
    assert sha256_hex(normalized) == case["text_sha256"]
    assert text_sha256(case["input"]) == case["text_sha256"]
    assert char_count(normalized) == case["char_count"]


@pytest.mark.parametrize("case", VECTORS["split_bucket"], ids=_ids(VECTORS["split_bucket"]))
def test_split_bucket_vector(case: dict) -> None:
    if "error" in case:
        with pytest.raises(ValueError):
            split_bucket(case["group_key"])
        return
    assert split_bucket(case["group_key"]) == case["split_bucket"]


def test_normalization_is_idempotent() -> None:
    for case in VECTORS["normalization"]:
        if "normalized" in case:
            assert normalize_text(case["normalized"]) == case["normalized"], case["id"]


def test_trim_chars_match_the_rule() -> None:
    # Lista z kroku 4 reguły (contracts/text/normalization.v1.md): White_Space oraz U+FEFF.
    expected = [*range(0x0009, 0x000E), 0x0020, 0x0085, 0x00A0, 0x1680, *range(0x2000, 0x200B),
                0x2028, 0x2029, 0x202F, 0x205F, 0x3000, 0xFEFF]
    assert sorted(ord(ch) for ch in TRIM_CHARS) == expected


def test_text_module_has_no_invisible_literals() -> None:
    # Znaki niewidoczne w źródle giną przy edycji i kopiowaniu, więc moduł zapisuje je sekwencjami \uXXXX.
    source = Path(text_module.__file__).read_text(encoding="utf-8")
    invisible = sorted({f"U+{ord(ch):04X}" for ch in source
                        if ch not in " \n" and unicodedata.category(ch) in {"Zs", "Zl", "Zp", "Cc", "Cf"}})
    assert invisible == []
