"""Self-test roli GENERATE (#39) w obrazie generatora: zapis do własnego prefiksu, odmowa do cudzego."""

from __future__ import annotations

import json

from botocore.exceptions import ClientError

from .log import event


class SelfTestError(RuntimeError):
    pass


def run(s3, bucket: str, run_id: str) -> None:
    body = json.dumps({"step": "generate", "run_id": run_id}).encode()
    own = f"runs/{run_id}/steps/generate/selftest.json"
    foreign = f"runs/{run_id}/steps/validate/selftest-from-generate.json"
    s3.put_object(Bucket=bucket, Key=own, Body=body, ContentType="application/json")
    try:
        s3.put_object(Bucket=bucket, Key=foreign, Body=body, ContentType="application/json")
    except ClientError as exc:
        if exc.response.get("Error", {}).get("Code") != "AccessDenied":
            raise SelfTestError(f"zapis poza prefiksem: oczekiwano AccessDenied, jest {exc}") from exc
    else:
        raise SelfTestError(f"rola etapu generate zapisała poza swoim prefiksem: {foreign}")
    event("selftest_passed", step="generate", own_prefix="ok", foreign_prefix="denied")
