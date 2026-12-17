"""Eksport listy cech (contracts/features) musi odpowiadać pakietowi detector_features.

Plik JSON jest wejściem dla konsumentów spoza Pythona (Worker web: słownik 38 cech
po polsku i test jego pokrycia). Test czyta schema.py bez importu pakietu, więc nie
wymaga spaCy.
"""

from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCHEMA_PY = ROOT / "packages" / "features" / "src" / "detector_features" / "schema.py"


def _package_schema() -> dict:
    ns: dict = {}
    exec(compile(SCHEMA_PY.read_text(encoding="utf-8"), str(SCHEMA_PY), "exec"), ns)  # noqa: S102 — plik z repo
    return ns


def test_exported_feature_schema_matches_package() -> None:
    ns = _package_schema()
    path = ROOT / "contracts" / "features" / f"feature-schema.v{ns['FEATURE_SCHEMA_VERSION']}.json"
    assert path.exists(), (
        f"Brak {path.relative_to(ROOT)}: po zmianie FEATURE_SCHEMA_VERSION dodaj eksport listy cech."
    )
    exported = json.loads(path.read_text(encoding="utf-8"))
    assert exported["feature_schema_version"] == ns["FEATURE_SCHEMA_VERSION"]
    assert exported["features"] == list(ns["FEATURE_NAMES"]), "kolejność i nazwy cech muszą być identyczne"
    assert exported["groups"]["shallow"] == list(ns["SHALLOW_FEATURES"])
    assert exported["groups"]["zipf"] == list(ns["ZIPF_FEATURES"])
    assert exported["groups"]["dynamics"] == list(ns["DYNAMICS_FEATURES"])
    assert exported["length_features"] == list(ns["LENGTH_FEATURES"])
    assert set(exported["length_features"]) <= set(exported["features"])
