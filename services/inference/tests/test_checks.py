"""Kontrole wejścia bez modelu spaCy: problemy RFC 9457 względem fikstur kontraktu, sekret X-Origin-Verify."""

from __future__ import annotations

import json
from pathlib import Path

import pytest

from app import checks

FIXTURES = Path(__file__).resolve().parents[3] / "contracts" / "inference" / "fixtures"
EXTENSIONS = ("token_count", "min_tokens", "char_count", "max_chars", "detected_language")


@pytest.mark.parametrize("fixture", sorted(FIXTURES.glob("problem-*.json")), ids=lambda p: p.stem)
def test_problem_matches_contract_fixture(fixture):
    expected = json.loads(fixture.read_text(encoding="utf-8"))
    details = {key: expected[key] for key in EXTENSIONS if key in expected}
    assert checks.problem(expected["code"], expected["request_id"], **details) == expected


def test_every_contract_code_has_a_problem():
    schema = json.loads((FIXTURES.parent / "problem.v1.schema.json").read_text(encoding="utf-8"))
    assert set(checks.PROBLEMS) == set(schema["properties"]["code"]["enum"])


@pytest.mark.parametrize(
    ("value", "expected"),
    [("jeden", ("jeden",)), ("stary\nnowy\n", ("stary", "nowy")), ("  jeden  \n\n", ("jeden",))],
)
def test_origin_secret_parameter(value, expected):
    assert checks.parse_origin_secrets(value) == expected


@pytest.mark.parametrize("value", ["", " \n ", "a\nb\nc"])
def test_origin_secret_parameter_rejects_bad_values(value):
    with pytest.raises(ValueError):
        checks.parse_origin_secrets(value)


def _gateway(secret):
    headers = {} if secret is None else {"x-origin-verify": secret}
    return {"headers": headers, "requestContext": {}}


def test_origin_accepts_both_secrets_during_rotation():
    for secret in ("stary", "nowy"):
        checks.check_origin(_gateway(secret), ("stary", "nowy"))


@pytest.mark.parametrize("secret", [None, "", "inny", "stary "])
def test_origin_rejects_missing_or_wrong_secret(secret):
    with pytest.raises(checks.Rejected) as rejected:
        checks.check_origin(_gateway(secret), ("stary",))
    assert rejected.value.status == 403


def test_direct_invoke_skips_origin_check():
    checks.check_origin({"body": "{}"}, ("stary",))
