"""Niezmienniki kontraktu POST /evaluate (C1), których nie da się wyrazić w JSON Schema.

Używane przez testy fikstur (contracts/tests) i — docelowo — przez testy kontraktowe usługi
oceny (services/inference), które sprawdzają prawdziwe odpowiedzi Lambdy (zadanie M04).

Każda funkcja zwraca listę opisów naruszeń; pusta lista = odpowiedź zgodna.
Numeracja I5, I7–I9 według projektu prototypu (etap IV, podrozdz. 5.5) i FE-07.
"""

from __future__ import annotations

import json
import math
from pathlib import Path
from typing import Any

CONTRACTS_DIR = Path(__file__).resolve().parents[1]
TOLERANCE = 1e-4
WHOLE_MODE_MAX_TOKENS = 800


def load_feature_schema(version: str) -> dict[str, Any]:
    path = CONTRACTS_DIR / "features" / f"feature-schema.v{version}.json"
    return json.loads(path.read_text(encoding="utf-8"))


def expected_category(probability: float, human_max: float, ai_min: float) -> str:
    """I5: kategoria wynika z ai_probability i progów modelu."""
    if probability <= human_max:
        return "human_style"
    if probability >= ai_min:
        return "ai_style"
    return "ambiguous"


def check_response(resp: dict[str, Any]) -> list[str]:
    errors: list[str] = []
    model, doc, expl = resp["model"], resp["document"], resp["explanation"]
    th = model["thresholds"]

    if not th["human_max"] < th["ai_min"]:
        errors.append("thresholds: human_max musi być mniejsze niż ai_min")

    # I5
    cat = expected_category(doc["ai_probability"], th["human_max"], th["ai_min"])
    if doc["category"] != cat:
        errors.append(f"I5: category={doc['category']!r}, oczekiwano {cat!r}")

    # Tryb oceny (WF-C-05, U-30)
    mode = "whole" if doc["token_count"] <= WHOLE_MODE_MAX_TOKENS else "windows"
    if doc["mode"] != mode:
        errors.append(f"mode={doc['mode']!r} dla {doc['token_count']} tokenów, oczekiwano {mode!r}")

    # Kalibracja (U-19): bez kalibracji ai_probability = sigmoid(logit)
    if not model["calibration"]["calibrated"]:
        sig = 1.0 / (1.0 + math.exp(-doc["logit"]))
        if abs(sig - doc["ai_probability"]) > TOLERANCE:
            errors.append("calibration: bez kalibracji ai_probability musi równać się sigmoid(logit)")

    # I7
    shaps = [f["shap"] for f in expl["top_features"]]
    if [abs(s) for s in shaps] != sorted((abs(s) for s in shaps), reverse=True):
        errors.append("I7: top_features nie są posortowane malejąco według |shap|")
    total = expl["base_value"] + sum(shaps) + expl["rest_shap_sum"]
    if abs(total - doc["logit"]) > TOLERANCE:
        errors.append(f"I7: base_value + Σ shap + rest_shap_sum = {total:.6f} ≠ logit {doc['logit']}")

    # I8
    fs = load_feature_schema(model["feature_schema_version"])
    names = set(fs["features"])
    for f in expl["top_features"]:
        if f["name"] not in names:
            errors.append(f"I8: cecha {f['name']!r} spoza schematu v{model['feature_schema_version']}")
    if len({f["name"] for f in expl["top_features"]}) != len(expl["top_features"]):
        errors.append("I8: powtórzona cecha w top_features")

    # OOD (WF-C-09, U-09, U-31)
    ood = doc["ood_features"]
    for f in ood:
        if f["name"] not in names:
            errors.append(f"OOD: cecha {f['name']!r} spoza schematu")
        if not f["p1"] < f["p99"]:
            errors.append(f"OOD: {f['name']}: p1 musi być mniejsze niż p99")
        if f["p1"] <= f["value"] <= f["p99"]:
            errors.append(f"OOD: {f['name']}: wartość w zakresie p1–p99 nie jest poza rozkładem")
    if doc["mode"] == "whole":
        flag = len(ood) >= model["ood_min_features"]
        if doc["out_of_distribution"] != flag:
            errors.append("OOD: w trybie whole flaga ⇔ liczba cech poza p1–p99 ≥ ood_min_features")
    else:
        length = set(fs.get("length_features", []))
        bad = [f["name"] for f in ood if f["name"] in length]
        if bad:
            errors.append(f"U-31: w trybie windows cechy długości nie liczą się do OOD: {bad}")
    if not doc["out_of_distribution"] and ood and doc["mode"] == "windows":
        errors.append("OOD: w trybie windows ood_features niepuste wymaga flagi (suma cech z okien spełniających regułę)")

    return errors
