"""Log ocen do kolejki SQS `inference-log` (contracts/pipeline/inference-log.v1; WF-C-16, U-15; etap IV 6.2 krok 8).

Jedna wiadomość na ocenę albo odrzucenie tekstu klienta (TEXT_TOO_LONG, TEXT_TOO_SHORT, TEXT_NOT_POLISH). Bez
surowego tekstu (ADR-0006, WN-10): hash i długość tekstu znormalizowanego, wynik, nazwy cech, wektor cech.

Wysyłka jest synchroniczna — po zwróceniu odpowiedzi Lambda zamraża środowisko, więc nie ma „tła” — z krótkimi
limitami czasu. Błąd wysyłki trafia tylko do logu CloudWatch; klient dostaje odpowiedź niezależnie od niego.
Ponowienie (retry botocore) wysyła tę samą treść, więc konsument odrzuci duplikat po (created_at, request_id).
"""

from __future__ import annotations

import json
from datetime import UTC, datetime

SCHEMA_VERSION = "1.0"
# Odrzucenia przypisane tekstowi klienta (contracts/pipeline/README.md). INVALID_BODY i ORIGIN_NOT_ALLOWED nie mają
# tekstu do oceny, a INTERNAL zaburzałby agregaty dryfu (#75) — te nie trafiają do logu.
LOGGED_REJECTIONS = frozenset({"TEXT_TOO_LONG", "TEXT_TOO_SHORT", "TEXT_NOT_POLISH"})
FEATURE_DECIMALS = 6


def timestamp(moment: datetime) -> str:
    """RFC 3339 w UTC z milisekundami, np. 2026-12-17T05:12:03.418Z."""
    moment = moment.astimezone(UTC)
    return moment.strftime("%Y-%m-%dT%H:%M:%S.") + f"{moment.microsecond // 1000:03d}Z"


def _base(*, request_id: str, created_at: str, model_version: str, feature_schema_version: str, text_sha256: str,
          char_count: int, token_count: int | None, cold_start: bool, processing_ms: float) -> dict:
    return {
        "schema_version": SCHEMA_VERSION,
        "request_id": request_id,
        "created_at": created_at,
        "model_version": model_version,
        "feature_schema_version": feature_schema_version,
        "text_sha256": text_sha256,
        "char_count": char_count,
        "token_count": token_count,
        "cold_start": cold_start,
        "processing_ms": int(round(processing_ms)),
    }


def evaluation_message(response: dict, *, created_at: str, text_sha256: str, features, window_count: int,
                       cold_start: bool) -> dict:
    """Wiadomość dla oceny — z odpowiedzi API 1.1, żeby log i odpowiedź nie mogły się rozjechać."""
    document = response["document"]
    return {
        **_base(
            request_id=response["request_id"],
            created_at=created_at,
            model_version=response["model"]["version"],
            feature_schema_version=response["model"]["feature_schema_version"],
            text_sha256=text_sha256,
            char_count=document["char_count"],
            token_count=document["token_count"],
            cold_start=cold_start,
            processing_ms=response["timing"]["processing_ms"],
        ),
        "error_code": None,
        "ai_probability": document["ai_probability"],
        "logit": document["logit"],
        "category": document["category"],
        "out_of_distribution": document["out_of_distribution"],
        "ood_features": [f["name"] for f in document["ood_features"]],
        "top_features": [f["name"] for f in response["explanation"]["top_features"]],
        "features": [round(float(v), FEATURE_DECIMALS) for v in features],  # w trybie windows: średnia ważona okien
        "window_count": window_count,
        "mixed_content_flag": False,  # wykrywanie treści mieszanej jest poza prototypem (U-24)
    }


def rejection_message(*, error_code: str, request_id: str, created_at: str, model_version: str,
                      feature_schema_version: str, text_sha256: str, char_count: int, token_count: int | None,
                      cold_start: bool, processing_ms: float) -> dict:
    """Wiadomość dla odrzucenia: pola wyniku null, listy puste; token_count null tylko przy TEXT_TOO_LONG."""
    if error_code not in LOGGED_REJECTIONS:
        raise ValueError(f"{error_code} nie trafia do inference-log")
    return {
        **_base(
            request_id=request_id,
            created_at=created_at,
            model_version=model_version,
            feature_schema_version=feature_schema_version,
            text_sha256=text_sha256,
            char_count=char_count,
            token_count=None if error_code == "TEXT_TOO_LONG" else token_count,
            cold_start=cold_start,
            processing_ms=processing_ms,
        ),
        "error_code": error_code,
        "ai_probability": None,
        "logit": None,
        "category": None,
        "out_of_distribution": None,
        "ood_features": [],
        "top_features": [],
        "features": None,
        "window_count": None,
        "mixed_content_flag": None,
    }


class Sender:
    """Wysyła wiadomości do kolejki; nigdy nie rzuca wyjątku do handlera."""

    def __init__(self, queue_url: str, client) -> None:
        self.queue_url = queue_url
        self.client = client

    def send(self, message: dict) -> bool:
        try:
            self.client.send_message(QueueUrl=self.queue_url, MessageBody=json.dumps(message, ensure_ascii=False))
            return True
        except Exception as exc:  # noqa: BLE001 — log ocen nie może zepsuć odpowiedzi klientowi
            print(json.dumps({
                "event": "inference_log_failed",
                "error_type": type(exc).__name__,
                "request_id": message.get("request_id"),
                "error_code": message.get("error_code"),
            }))
            return False


def sqs_client():
    """Klient SQS z krótkimi limitami: wysyłka jest na ścieżce odpowiedzi (limit Workera 28 s)."""
    import boto3  # jest w obrazie bazowym Lambdy
    from botocore.config import Config

    return boto3.client("sqs", config=Config(connect_timeout=1, read_timeout=2,
                                             retries={"max_attempts": 2, "mode": "standard"}))
