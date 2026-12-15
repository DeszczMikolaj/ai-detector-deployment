"""Wagi z lustra S3 (ADR-0014): manifest → pobranie → weryfikacja SHA-256 przed startem modelu."""

from __future__ import annotations

import hashlib
import json
from dataclasses import dataclass
from pathlib import Path

CHUNK = 8 * 1024 * 1024


class WeightsIntegrityError(RuntimeError):
    """Kod błędu kontraktu R01: WEIGHTS_INTEGRITY."""


@dataclass(frozen=True)
class Weights:
    bucket: str
    key: str
    sha256: str
    size_bytes: int
    model: str
    quantization: str


def parse_s3_uri(uri: str) -> tuple[str, str]:
    if not uri.startswith("s3://") or "/" not in uri[5:]:
        raise ValueError(f"Oczekiwano s3://bucket/klucz: {uri}")
    bucket, key = uri[5:].split("/", 1)
    return bucket, key


def load_manifest(s3, manifest_uri: str) -> Weights:
    bucket, key = parse_s3_uri(manifest_uri)
    manifest = json.loads(s3.get_object(Bucket=bucket, Key=key)["Body"].read())
    w = manifest["weights"]
    return Weights(bucket=bucket, key=w["key"], sha256=w["sha256"], size_bytes=int(w["size_bytes"]),
                   model=manifest["model"], quantization=manifest["quantization"])


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as f:
        while chunk := f.read(CHUNK):
            digest.update(chunk)
    return digest.hexdigest()


def fetch(s3, weights: Weights, target: Path) -> None:
    """Pobiera wagi i sprawdza SHA-256; przy niezgodności usuwa plik i zgłasza WEIGHTS_INTEGRITY."""
    s3.download_file(weights.bucket, weights.key, str(target))
    actual = sha256_file(target)
    if actual != weights.sha256:
        target.unlink(missing_ok=True)
        raise WeightsIntegrityError(f"SHA-256 wag {actual} ≠ {weights.sha256} (manifest)")
