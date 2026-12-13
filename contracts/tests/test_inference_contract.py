"""Testy kontraktu usługi oceny (C1, C2): schematy, fikstury i niezmienniki.

Uruchomienie z katalogu głównego repo:
    pip install -r contracts/requirements-test.txt
    pytest -q contracts/tests
"""

from __future__ import annotations

import copy
import json
from pathlib import Path
from typing import Any

import pytest
from jsonschema import Draft202012Validator

from invariants import check_response

INFERENCE = Path(__file__).resolve().parents[1] / "inference"
FIXTURES = INFERENCE / "fixtures"


def _load(path: Path) -> Any:
    return json.loads(path.read_text(encoding="utf-8"))


SCHEMAS = {
    "request": _load(INFERENCE / "evaluate-request.v1.schema.json"),
    "response": _load(INFERENCE / "evaluate-response.v1.schema.json"),
    "problem": _load(INFERENCE / "problem.v1.schema.json"),
}


def _strict(schema: Any) -> Any:
    """Kopia schematu bez dodatkowych pól: wyłapuje literówki w fiksturach.

    Same schematy są otwarte (tolerant reader), żeby wersje 1.x mogły dodawać pola bez
    psucia konsumenta; fikstury mają jednak zawierać wyłącznie pola zadeklarowane.
    """
    if isinstance(schema, dict):
        out = {k: _strict(v) for k, v in schema.items()}
        # tylko deklaracje obiektów; bloki if/then/else zawężają te same pola i nie mają "type"
        if out.get("type") == "object" and "properties" in out and "additionalProperties" not in out:
            out["additionalProperties"] = False
        return out
    if isinstance(schema, list):
        return [_strict(v) for v in schema]
    return schema


def _validator(kind: str, strict: bool = False) -> Draft202012Validator:
    schema = SCHEMAS[kind]
    return Draft202012Validator(_strict(copy.deepcopy(schema)) if strict else schema)


def _errors(kind: str, instance: Any, strict: bool = False) -> list[str]:
    return [f"{'/'.join(map(str, e.absolute_path)) or '<root>'}: {e.message}"
            for e in _validator(kind, strict).iter_errors(instance)]


def _fixtures(prefix: str) -> list[Path]:
    return sorted(FIXTURES.glob(f"{prefix}-*.json"))


@pytest.mark.parametrize("kind", sorted(SCHEMAS))
def test_schema_is_valid_draft_2020_12(kind: str) -> None:
    Draft202012Validator.check_schema(SCHEMAS[kind])


def test_fixture_sets_are_not_empty() -> None:
    assert _fixtures("ok") and _fixtures("problem") and _fixtures("request")
    assert sorted((FIXTURES / "invalid").glob("*.json"))


@pytest.mark.parametrize("path", _fixtures("request"), ids=lambda p: p.name)
def test_request_fixture_is_valid(path: Path) -> None:
    assert _errors("request", _load(path), strict=True) == []


def test_request_rejects_too_long_and_empty_text() -> None:
    assert _errors("request", {"text": "a" * 20_001})
    assert _errors("request", {"text": ""})
    assert _errors("request", {"text": "ok", "extra": 1})
    assert _errors("request", {"text": "ą" * 20_000}) == []  # limit w punktach kodowych


@pytest.mark.parametrize("path", _fixtures("ok"), ids=lambda p: p.name)
def test_response_fixture_matches_schema_strictly(path: Path) -> None:
    assert _errors("response", _load(path), strict=True) == []


@pytest.mark.parametrize("path", _fixtures("ok"), ids=lambda p: p.name)
def test_response_fixture_satisfies_invariants(path: Path) -> None:
    assert check_response(_load(path)) == []


@pytest.mark.parametrize("path", _fixtures("problem"), ids=lambda p: p.name)
def test_problem_fixture_matches_schema_strictly(path: Path) -> None:
    assert _errors("problem", _load(path), strict=True) == []


@pytest.mark.parametrize("path", sorted((FIXTURES / "invalid").glob("*.json")), ids=lambda p: p.name)
def test_invalid_fixture_is_rejected(path: Path) -> None:
    kind = "problem" if path.name.startswith("invalid-problem") else "response"
    assert _errors(kind, _load(path)), f"{path.name} powinna być odrzucona przez schemat {kind}"


def test_response_schema_is_tolerant_to_new_optional_fields() -> None:
    """Wersja 1.x może dodać pole; konsument walidujący schematem 1.1 nie może go odrzucić."""
    resp = _load(FIXTURES / "ok-whole-ai.json")
    resp["schema_version"] = "1.2"
    resp["document"]["new_field_from_1_2"] = {"anything": True}
    assert _errors("response", resp) == []


def test_strict_mode_catches_typos_in_fixtures() -> None:
    resp = _load(FIXTURES / "ok-whole-ai.json")
    resp["document"]["ai_probabilty"] = resp["document"]["ai_probability"]  # literówka
    assert _errors("response", resp) == []  # schemat otwarty: konsument toleruje
    assert _errors("response", resp, strict=True)  # test fikstur: wyłapuje


def test_invariant_checker_detects_violations() -> None:
    resp = _load(FIXTURES / "ok-whole-ai.json")
    resp["document"]["category"] = "human_style"
    resp["explanation"]["rest_shap_sum"] += 0.5
    resp["explanation"]["top_features"][0]["name"] = "Not_A_Feature"
    errors = check_response(resp)
    assert any(e.startswith("I5") for e in errors)
    assert any(e.startswith("I7") for e in errors)
    assert any(e.startswith("I8") for e in errors)


def test_problem_codes_cover_handler_errors() -> None:
    codes = set(SCHEMAS["problem"]["properties"]["code"]["enum"])
    covered = {_load(p)["code"] for p in _fixtures("problem")}
    assert covered == codes, f"brak fikstur dla: {sorted(codes - covered)}"
