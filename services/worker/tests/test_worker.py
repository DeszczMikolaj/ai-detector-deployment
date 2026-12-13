import urllib.error
import urllib.request

import pytest
from botocore.exceptions import ClientError

from detector_worker import __main__ as cli
from detector_worker import selftest


class FakeS3:
    """Atrapa S3 z polityką „tylko własny prefiks”."""

    def __init__(self, allowed_prefix: str, foreign_error: str = "AccessDenied"):
        self.allowed_prefix = allowed_prefix
        self.foreign_error = foreign_error
        self.keys = []

    def put_object(self, Bucket, Key, Body, ContentType):  # noqa: N803 — sygnatura boto3
        if not Key.startswith(self.allowed_prefix):
            if self.foreign_error is None:
                self.keys.append(Key)
                return {}
            raise ClientError({"Error": {"Code": self.foreign_error}}, "PutObject")
        self.keys.append(Key)
        return {}


def test_self_test_passes_when_only_own_prefix_is_writable():
    s3 = FakeS3("runs/selftest/steps/validate/")

    result = selftest.run(s3, "bucket", "validate", "selftest", check_imds=lambda: False)

    assert result == {"step": "validate", "own_prefix": "ok", "foreign_prefix": "denied", "imds": "unreachable"}
    assert s3.keys == ["runs/selftest/steps/validate/selftest.json"]


def test_self_test_fails_when_role_can_write_elsewhere():
    s3 = FakeS3("runs/selftest/steps/validate/", foreign_error=None)

    with pytest.raises(selftest.SelfTestError, match="poza swoim prefiksem"):
        selftest.run(s3, "bucket", "validate", "selftest", check_imds=lambda: False)


def test_self_test_fails_on_unexpected_error():
    s3 = FakeS3("runs/selftest/steps/train/", foreign_error="NoSuchBucket")

    with pytest.raises(selftest.SelfTestError, match="NoSuchBucket"):
        selftest.run(s3, "bucket", "train", "selftest", check_imds=lambda: False)


def test_reachable_imds_is_only_reported(capsys):
    s3 = FakeS3("runs/selftest/steps/generate/")

    result = selftest.run(s3, "bucket", "generate", "selftest", check_imds=lambda: True)

    assert result["imds"] == "reachable"
    assert '"event": "selftest_imds_reachable_warning"' in capsys.readouterr().out


def test_foreign_key_belongs_to_another_step():
    for step in ("validate", "generate", "extract", "train", "evaluate"):
        assert f"/steps/{step}/" not in selftest.foreign_key("r1", step)


# Bez prawdziwej sieci: runnery CI (Azure) mają własną usługę metadanych pod 169.254.169.254.
def test_imds_unreachable_when_connection_fails(monkeypatch):
    def refuse(request, timeout):
        raise urllib.error.URLError("connection refused")

    monkeypatch.setattr(urllib.request, "urlopen", refuse)
    assert selftest.imds_reachable(timeout_s=0.2) is False


def test_imds_reachable_when_token_is_issued(monkeypatch):
    class Response:
        status = 200

        def __enter__(self):
            return self

        def __exit__(self, *exc):
            return False

    monkeypatch.setattr(urllib.request, "urlopen", lambda request, timeout: Response())
    assert selftest.imds_reachable(timeout_s=0.2) is True


def test_cli_self_test_uses_default_run_id(monkeypatch, capsys):
    monkeypatch.setenv("ARTIFACTS_BUCKET", "bucket")
    monkeypatch.setattr(selftest, "imds_reachable", lambda: False)
    s3 = FakeS3("runs/selftest/steps/extract/")

    assert cli.main(["--step", "extract", "--mode", "self-test", "--params-uri", "unset", "--run-id", "unset"],
                    s3=s3) == 0
    assert '"event": "selftest_passed"' in capsys.readouterr().out


def test_cli_self_test_failure_exits_1(monkeypatch):
    monkeypatch.setattr(selftest, "imds_reachable", lambda: False)
    s3 = FakeS3("runs/selftest/steps/extract/", foreign_error=None)

    assert cli.main(["--step", "extract", "--mode", "self-test"], s3=s3) == 1


def test_cli_run_requires_params():
    assert cli.main(["--step", "validate"]) == 2


def test_cli_run_reports_not_implemented():
    assert cli.main(["--step", "train", "--params-uri", "s3://b/runs/1/steps/train/params.json",
                     "--run-id", "1"]) == cli.EXIT_NOT_IMPLEMENTED
