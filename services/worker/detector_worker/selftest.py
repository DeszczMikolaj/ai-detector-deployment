"""Tryb self-test (#39): sprawdza na prawdziwym AWS, że rola etapu pisze tylko do swojego prefiksu S3.

Zapis do `runs/{run_id}/steps/{step}/` musi się udać, do prefiksu innego etapu — skończyć się AccessDenied.

Dostęp do metadanych instancji (IMDS) jest tylko raportowany: Batch uruchamia kontenery na EC2 w sieci hosta, więc
limit przeskoków 1 z launch template go nie blokuje (sprawdzone na dev 05.12). Ryzyko zaakceptowane — rola instancji
ma tylko uprawnienia agenta ECS (ECR, rejestracja, logi), bez S3 i bazy.
"""

from __future__ import annotations

import json
import urllib.error
import urllib.request
from datetime import UTC, datetime

from botocore.exceptions import ClientError

from . import STEPS
from .log import event

IMDS_TOKEN_URL = "http://169.254.169.254/latest/api/token"


class SelfTestError(RuntimeError):
    pass


def own_key(run_id: str, step: str) -> str:
    return f"runs/{run_id}/steps/{step}/selftest.json"


def foreign_key(run_id: str, step: str) -> str:
    other = next(s for s in STEPS if s != step)
    return f"runs/{run_id}/steps/{other}/selftest-from-{step}.json"


def imds_reachable(timeout_s: float = 2.0) -> bool:
    """Czy kontener dostaje token IMDSv2? Przy limicie przeskoków 1 odpowiedź nie dociera do kontenera."""
    request = urllib.request.Request(
        IMDS_TOKEN_URL, method="PUT", headers={"X-aws-ec2-metadata-token-ttl-seconds": "60"}
    )
    try:
        with urllib.request.urlopen(request, timeout=timeout_s) as response:  # noqa: S310 — stały adres link-local
            return response.status == 200
    except (urllib.error.URLError, TimeoutError, OSError):
        return False


def run(s3, bucket: str, step: str, run_id: str, check_imds=imds_reachable) -> dict:
    body = json.dumps({"step": step, "run_id": run_id, "at": datetime.now(UTC).isoformat()}).encode()

    s3.put_object(Bucket=bucket, Key=own_key(run_id, step), Body=body, ContentType="application/json")
    event("selftest_own_prefix_ok", step=step, key=own_key(run_id, step))

    try:
        s3.put_object(Bucket=bucket, Key=foreign_key(run_id, step), Body=body, ContentType="application/json")
    except ClientError as exc:
        code = exc.response.get("Error", {}).get("Code")
        if code != "AccessDenied":
            raise SelfTestError(f"zapis poza prefiksem: oczekiwano AccessDenied, jest {code}") from exc
        event("selftest_foreign_prefix_denied", step=step, key=foreign_key(run_id, step))
    else:
        raise SelfTestError(f"rola etapu {step} zapisała poza swoim prefiksem: {foreign_key(run_id, step)}")

    imds = "reachable" if check_imds() else "unreachable"
    if imds == "reachable":
        event("selftest_imds_reachable_warning", step=step,
              note="kontener w sieci hosta widzi IMDS; ryzyko zaakceptowane (rola instancji bez S3 i bazy)")
    else:
        event("selftest_imds_unreachable", step=step)

    return {"step": step, "own_prefix": "ok", "foreign_prefix": "denied", "imds": imds}
