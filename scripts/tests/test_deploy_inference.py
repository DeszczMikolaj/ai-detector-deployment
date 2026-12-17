"""Testy skryptu wdrożenia na fake kliencie Lambdy (bez AWS)."""

from __future__ import annotations

import io
import json
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import deploy_inference as d  # noqa: E402

GOOD_BODY = {  # najważniejsze pola odpowiedzi 200 kontraktu 1.1
    "schema_version": "1.1",
    "model": {"version": "v1"},
    "document": {"ai_probability": 0.23, "category": "human_style"},
    "explanation": {"top_features": [{"name": f"f{i}"} for i in range(5)]},
    "timing": {"cold_start": False, "init_seconds": None, "processing_ms": 48.0},
}


def http(status: int, body) -> dict:
    return {"Payload": io.BytesIO(json.dumps({"statusCode": status, "body": json.dumps(body)}).encode())}


class FakeLambda:
    def __init__(self, responses_for_text, *, alias_version="4", versions=("1", "4", "5"), state="Active"):
        self.responses_for_text = responses_for_text  # funkcja: (tekst, nr wywołania) -> odpowiedź invoke
        self.alias_version = alias_version
        self.versions = versions
        self.state = state
        self.invocations: list[tuple[str, str]] = []
        self.updates: list[dict] = []

    def invoke(self, FunctionName, Qualifier, Payload):
        text = json.loads(json.loads(Payload)["body"])["text"]
        self.invocations.append((Qualifier, text))
        response = self.responses_for_text(text, len(self.invocations))
        if isinstance(response, Exception):
            raise response
        return response

    def list_versions_by_function(self, FunctionName, Marker=None):
        return {"Versions": [{"Version": "$LATEST"}] + [{"Version": v} for v in self.versions]}

    def get_alias(self, FunctionName, Name):
        return {"FunctionVersion": self.alias_version, "RevisionId": "rev-1"}

    def get_function_configuration(self, FunctionName, Qualifier):
        return {"State": self.state, "CodeSha256": "abc", "Environment": {"Variables": {"MODEL_URI": "s3://b/models/v1/"}}}

    def update_alias(self, **kwargs):
        self.updates.append(kwargs)


def healthy(text, n):
    return http(400, {"error": "x"}) if not text.strip() else http(200, GOOD_BODY)


def run(client, **kwargs):
    defaults = dict(function="fn", alias="champion", version=None, expect_model_version=None,
                    attempts=3, wait_s=0, switch=True, log=lambda _: None)
    return d.deploy(client, **{**defaults, **kwargs})


def test_switches_alias_to_latest_version_after_smoke_test():
    client = FakeLambda(healthy)
    assert run(client) == "5"
    assert {q for q, _ in client.invocations} == {"5"}  # testujemy nową wersję, nie alias
    assert client.updates == [{"FunctionName": "fn", "Name": "champion", "FunctionVersion": "5", "RevisionId": "rev-1"}]


def test_warm_up_retries_after_cold_start_timeout():
    def flaky(text, n):
        if n == 1:
            return {"FunctionError": "Unhandled", "Payload": io.BytesIO(b'{"errorType":"Runtime.ExitError"}')}
        if n == 2:
            return TimeoutError("read timeout")
        return healthy(text, n)

    client = FakeLambda(flaky)
    assert run(client) == "5"
    assert len(client.updates) == 1


def test_gives_up_and_keeps_alias_when_version_never_answers():
    client = FakeLambda(lambda text, n: http(500, {"error": "x"}))
    with pytest.raises(d.DeployError, match="po 3 próbach"):
        run(client)
    assert client.updates == []


def test_smoke_test_rejects_wrong_model_version():
    client = FakeLambda(healthy)
    with pytest.raises(d.DeployError, match="model.version"):
        run(client, expect_model_version="v2")
    assert client.updates == []


def test_smoke_test_rejects_missing_explanation():
    body = {**GOOD_BODY, "explanation": {}}
    client = FakeLambda(lambda text, n: http(400, {}) if not text.strip() else http(200, body))
    with pytest.raises(d.DeployError, match="top_features"):
        run(client)
    assert client.updates == []


def test_smoke_test_requires_input_validation():
    client = FakeLambda(lambda text, n: http(200, GOOD_BODY))  # pusty tekst też daje 200
    with pytest.raises(d.DeployError, match="400"):
        run(client)
    assert client.updates == []


def test_no_switch_only_tests():
    client = FakeLambda(healthy)
    run(client, switch=False)
    assert client.updates == []


def test_explicit_version_for_rollback():
    client = FakeLambda(healthy, alias_version="5")
    assert run(client, version="4") == "4"
    assert client.updates[0]["FunctionVersion"] == "4"


def test_already_current_version_does_not_update():
    client = FakeLambda(healthy, alias_version="5")
    run(client)
    assert client.updates == []


def test_inactive_version_is_rejected():
    client = FakeLambda(healthy, state="Pending")
    with pytest.raises(d.DeployError, match="nie jest aktywna"):
        run(client)
    assert client.invocations == []


def test_smoke_test_rejects_contract_1_0_body():
    old = {"label": "human", "ai_probability": 0.23, "explanation": GOOD_BODY["explanation"], "model_version": "v1"}
    assert {p.split("=")[0] for p in d.check_evaluation(old, "v1")} == {
        "schema_version", "document.category", "document.ai_probability", "model.version"}


class FakeS3:
    def __init__(self, content: bytes):
        self.content = content
        self.requests = []

    def get_object(self, Bucket, Key):
        self.requests.append((Bucket, Key))
        return {"Body": io.BytesIO(self.content)}


class FakeWaiter:
    def wait(self, **_):
        pass


class FakeConfigLambda:
    def __init__(self, variables):
        self.variables = dict(variables)
        self.updates = []

    def get_function_configuration(self, FunctionName):
        return {"Environment": {"Variables": dict(self.variables)}, "RevisionId": "rev-7", "LastUpdateStatus": "Successful"}

    def update_function_configuration(self, **kwargs):
        self.updates.append(kwargs)
        self.variables = kwargs["Environment"]["Variables"]

    def get_waiter(self, _name):
        return FakeWaiter()


def test_pins_model_sha256_of_checksums_and_keeps_other_variables():
    import hashlib

    client = FakeConfigLambda({"MODEL_URI": "s3://bucket/models/v1.1/", "ORIGIN_VERIFY_PARAM": "/p"})
    s3 = FakeS3(b'{"model.ubj": "abc"}')
    d.pin_model_sha256(client, s3, "fn", lambda _: None)
    assert s3.requests == [("bucket", "models/v1.1/checksums.json")]
    assert client.updates == [{
        "FunctionName": "fn",
        "Environment": {"Variables": {"MODEL_URI": "s3://bucket/models/v1.1/", "ORIGIN_VERIFY_PARAM": "/p",
                                      "MODEL_SHA256": hashlib.sha256(b'{"model.ubj": "abc"}').hexdigest()}},
        "RevisionId": "rev-7",
    }]


def test_current_model_sha256_is_not_rewritten():
    import hashlib

    sha = hashlib.sha256(b"{}").hexdigest()
    client = FakeConfigLambda({"MODEL_URI": "s3://bucket/models/v1/", "MODEL_SHA256": sha})
    d.pin_model_sha256(client, FakeS3(b"{}"), "fn", lambda _: None)
    assert client.updates == []
