"""Spójność wektorów testowych normalizacji tekstu i kubełka podziału (contracts/text/).

Test nie korzysta z implementacji normalizacji: sprawdza tylko, że wektory są wewnętrznie spójne
(hash i liczba znaków wynikają z oczekiwanego tekstu, kubełek z klucza grupy). Implementacje
sprawdzają swoje testy: packages/features/tests/test_text.py (Python) i admin-api (Java, R03).
"""

from __future__ import annotations

import hashlib
import json
import re
import unicodedata
from pathlib import Path

import pytest

from pipeline_invariants import split_bucket

VECTORS = json.loads((Path(__file__).resolve().parents[1] / "text" / "vectors.v1.json").read_text(encoding="utf-8"))
NORMALIZATION = VECTORS["normalization"]
SPLIT = VECTORS["split_bucket"]
ERRORS = {"EMPTY_AFTER_NORMALIZATION", "UNPAIRED_SURROGATE", "INVALID_GROUP_KEY"}
TRIM = set("\u0009\u000a\u000b\u000c\u000d \u0085      　﻿") | {
    chr(c) for c in range(0x2000, 0x200B)
}


def test_ids_are_unique() -> None:
    ids = [c["id"] for c in NORMALIZATION] + [c["id"] for c in SPLIT]
    assert len(ids) == len(set(ids))


@pytest.mark.parametrize("case", NORMALIZATION, ids=[c["id"] for c in NORMALIZATION])
def test_normalization_vector_is_consistent(case: dict) -> None:
    if "error" in case:
        assert case["error"] in ERRORS
        assert not {"normalized", "text_sha256", "char_count"} & case.keys()
        return
    out = case["normalized"]
    assert hashlib.sha256(out.encode("utf-8")).hexdigest() == case["text_sha256"]
    assert len(out) == case["char_count"]
    assert unicodedata.is_normalized("NFC", out)
    assert "\r" not in out
    assert out[0] not in TRIM and out[-1] not in TRIM


@pytest.mark.parametrize("case", SPLIT, ids=[c["id"] for c in SPLIT])
def test_split_vector_is_consistent(case: dict) -> None:
    if "error" in case:
        assert case["error"] == "INVALID_GROUP_KEY"
        assert not re.fullmatch(r"[0-9a-f]{64}", case["group_key"])
        return
    assert split_bucket(case["group_key"]) == case["split_bucket"]


def test_vectors_cover_the_known_pitfalls() -> None:
    ids = {c["id"] for c in NORMALIZATION}
    required = {"polish-decomposed", "crlf", "cr-then-crlf", "trim-nbsp", "trim-bom", "control-not-trimmed", "emoji",
                "nfc-singletons", "empty", "unpaired-surrogate"}
    assert required <= ids, f"brak wektorów: {sorted(required - ids)}"
