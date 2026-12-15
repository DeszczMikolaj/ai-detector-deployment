import hashlib
import io
import json

import pytest

from detector_generator import __main__ as cli
from detector_generator import measure, prompts, weights

WEIGHTS = b"fake-gguf-weights"
SHA = hashlib.sha256(WEIGHTS).hexdigest()
MANIFEST = {
    "model": "qwen3-8b", "quantization": "Q4_K_M",
    "weights": {"key": "llm/qwen3-8b/Q4_K_M/model.gguf", "sha256": SHA, "size_bytes": len(WEIGHTS)},
}


class FakeS3:
    def __init__(self, body=WEIGHTS, manifest=MANIFEST):
        self.body = body
        self.manifest = manifest
        self.put = {}

    def get_object(self, Bucket, Key):  # noqa: N803 — sygnatura boto3
        assert Key.endswith("manifest.json")
        return {"Body": io.BytesIO(json.dumps(self.manifest).encode())}

    def download_file(self, bucket, key, filename):
        with open(filename, "wb") as f:
            f.write(self.body)

    def put_object(self, Bucket, Key, Body, ContentType):  # noqa: N803
        self.put[Key] = json.loads(Body)


class FakeServer:
    instances = []

    def __init__(self, model, threads, ctx_size):
        self.model, self.threads, self.ctx_size = model, threads, ctx_size
        self.payloads = []
        self.stopped = False
        FakeServer.instances.append(self)

    def start(self):
        assert self.model.exists()
        return 12.5

    def chat(self, payload):
        self.payloads.append(payload)
        return {"choices": [{"message": {"content": "Dalszy ciąg tekstu."}, "finish_reason": "stop"}],
                "usage": {"prompt_tokens": 80, "completion_tokens": 450},
                "timings": {"predicted_per_second": 9.5, "prompt_per_second": 60.0}}

    def stop(self):
        self.stopped = True


def test_parse_s3_uri():
    assert weights.parse_s3_uri("s3://b/llm/x/manifest.json") == ("b", "llm/x/manifest.json")
    with pytest.raises(ValueError):
        weights.parse_s3_uri("llm/x")


def test_fetch_rejects_wrong_checksum(tmp_path):
    w = weights.load_manifest(FakeS3(), "s3://b/llm/qwen3-8b/Q4_K_M/manifest.json")
    target = tmp_path / "model.gguf"

    with pytest.raises(weights.WeightsIntegrityError):
        weights.fetch(FakeS3(body=b"tampered"), w, target)
    assert not target.exists()


def test_measure_writes_report(tmp_path, monkeypatch):
    monkeypatch.setattr(measure, "instance_info", lambda: {"instance_type": "m7i.2xlarge", "cpu_model": "x", "vcpus": 8})
    s3 = FakeS3()

    report = measure.run(s3, FakeServer, "s3://b/llm/qwen3-8b/Q4_K_M/manifest.json", "b", "measure-1",
                         samples=3, max_new_tokens=900, threads=8, ctx_size=4096, seed=1, workdir=tmp_path)

    assert "runs/measure-1/steps/generate/measurement.json" in s3.put
    assert report["summary"]["samples"] == 3
    assert report["summary"]["tokens_per_s_mean"] == 9.5
    assert report["timings"]["model_load_s"] == 12.5
    server = FakeServer.instances[-1]
    assert server.stopped
    assert server.payloads[0]["chat_template_kwargs"] == {"enable_thinking": False}
    assert [p["seed"] for p in server.payloads] == [1, 2, 3]


def test_summary_counts_thinking_leaks_and_length():
    samples = [{"seconds": 10, "tokens_per_s": 5, "completion_tokens": 100, "thinking_leak": True, "words": 380,
                "within_length_tolerance": True, "finish_reason": "stop"},
               {"seconds": 30, "tokens_per_s": 7, "completion_tokens": 300, "thinking_leak": False, "words": 120,
                "within_length_tolerance": False, "finish_reason": "length"}]

    summary = measure.summarize(samples)

    assert summary["seconds_p50"] == 20
    assert summary["seconds_max"] == 30
    assert summary["thinking_leaks"] == 1
    assert summary["within_length_tolerance"] == 1
    assert summary["truncated"] == 1


def test_prompts_cycle_through_paragraphs():
    texts = prompts.prompts(12)
    assert len(texts) == 12
    assert texts[0] == texts[10]
    assert texts[0].startswith("Napisz felieton")
    assert "około 400 słów" in texts[0]


def test_cli_measure(tmp_path, monkeypatch):
    monkeypatch.setenv("ARTIFACTS_BUCKET", "b")
    monkeypatch.setattr(measure, "instance_info", lambda: {})
    s3 = FakeS3()

    code = cli.main(["--mode", "measure", "--params-uri", "s3://b/llm/qwen3-8b/Q4_K_M/manifest.json",
                     "--run-id", "measure-2", "--samples", "2"], s3=s3, server_factory=FakeServer, workdir=tmp_path)

    assert code == 0
    assert "runs/measure-2/steps/generate/measurement.json" in s3.put


def test_cli_weights_integrity_exit_code(tmp_path, monkeypatch):
    monkeypatch.setenv("ARTIFACTS_BUCKET", "b")

    code = cli.main(["--mode", "measure", "--params-uri", "s3://b/llm/m/manifest.json"],
                    s3=FakeS3(body=b"tampered"), server_factory=FakeServer, workdir=tmp_path)

    assert code == cli.EXIT_WEIGHTS_INTEGRITY


def test_cli_other_modes():
    assert cli.main(["--mode", "run"]) == cli.EXIT_NOT_IMPLEMENTED
    assert cli.main(["--mode", "measure"]) == 2


class DenyForeignS3(FakeS3):
    def __init__(self, deny=True):
        super().__init__()
        self.deny = deny
        self.keys = []

    def put_object(self, Bucket, Key, Body, ContentType):  # noqa: N803
        from botocore.exceptions import ClientError

        if "/steps/generate/" not in Key and self.deny:
            raise ClientError({"Error": {"Code": "AccessDenied"}}, "PutObject")
        self.keys.append(Key)


def test_cli_self_test(monkeypatch):
    monkeypatch.setenv("ARTIFACTS_BUCKET", "b")
    assert cli.main(["--mode", "self-test"], s3=DenyForeignS3()) == 0
    assert cli.main(["--mode", "self-test"], s3=DenyForeignS3(deny=False)) == 1


def test_cli_sampling_flags_reach_request_and_report(tmp_path, monkeypatch):
    monkeypatch.setenv("ARTIFACTS_BUCKET", "b")
    monkeypatch.setattr(measure, "instance_info", lambda: {})
    s3 = FakeS3()

    cli.main(["--mode", "measure", "--params-uri", "s3://b/llm/m/manifest.json", "--run-id", "m3", "--samples", "1",
              "--presence-penalty", "0", "--temperature", "0.8"], s3=s3, server_factory=FakeServer, workdir=tmp_path)

    payload = FakeServer.instances[-1].payloads[0]
    assert payload["presence_penalty"] == 0
    assert payload["temperature"] == 0.8
    assert payload["top_k"] == 20
    assert s3.put["runs/m3/steps/generate/measurement.json"]["sampling"]["presence_penalty"] == 0
