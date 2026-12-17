"""Kontrole wejścia usługi oceny i błędy RFC 9457 (etap IV, podrozdz. 6.2 „Obsługa żądania” kroki 1–4; kontrakt C2).

Kontrole są ułożone od najtańszej, żeby odrzucenie nie uruchamiało analizy spaCy:
  1. nagłówek X-Origin-Verify (403) i treść żądania (400),
  2. limit długości na surowym tekście (413), przed normalizacją, żeby nie normalizować dowolnie długiego wejścia,
  3. liczba tokenów z samego tokenizatora (422 TEXT_TOO_SHORT, WF-C-02),
  4. język (422 TEXT_NOT_POLISH, WF-C-17).

Moduł nie trzyma stanu żądań; sekret i detektor języka przekazuje handler (faza init).
"""

from __future__ import annotations

import base64
import hmac
import json
import re
from dataclasses import dataclass, field

from detector_features import count_tokens
from detector_features.text import TextNormalizationError, normalize_text
from spacy.language import Language

MIN_TOKENS = 300  # WF-C-02; pole min_tokens w odpowiedzi 422
POLISH = "pl"
ORIGIN_HEADER = "x-origin-verify"  # API Gateway HTTP API (payload 2.0) podaje nagłówki małymi literami
REQUEST_ID_HEADER = "x-request-id"
PROBLEM_CONTENT_TYPE = "application/problem+json; charset=utf-8"

_UUID = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

# code → (status, title). Tytuły jak w fiksturach kontraktu; Worker i tak używa własnego katalogu komunikatów.
PROBLEMS: dict[str, tuple[int, str]] = {
    "INVALID_BODY": (400, "Nieprawidłowe ciało żądania"),
    "ORIGIN_NOT_ALLOWED": (403, "Żądanie spoza dozwolonego źródła"),
    "TEXT_TOO_LONG": (413, "Tekst jest za długi"),
    "TEXT_TOO_SHORT": (422, "Tekst jest za krótki"),
    "TEXT_NOT_POLISH": (422, "Tekst nie jest po polsku"),
    "INTERNAL": (500, "Nie udało się ocenić tekstu"),
}


@dataclass
class Rejected(Exception):
    """Żądanie odrzucone; `details` to pola rozszerzenia problemu (np. token_count, min_tokens)."""

    code: str
    details: dict = field(default_factory=dict)

    @property
    def status(self) -> int:
        return PROBLEMS[self.code][0]


def problem(code: str, request_id: str, **details) -> dict:
    """Ciało `application/problem+json` zgodne z `contracts/inference/problem.v1.schema.json`."""
    status, title = PROBLEMS[code]
    return {
        "type": "urn:tai-detektor:error:" + code.lower().replace("_", "-"),
        "title": title,
        "status": status,
        "code": code,
        "request_id": request_id,
        **details,
    }


def request_id(event: dict, fallback: str) -> str:
    """Echo `X-Request-Id` od Workera (UUIDv7), a gdy go brak lub jest niepoprawny — `fallback` (id wywołania Lambdy)."""
    value = (event.get("headers") or {}).get(REQUEST_ID_HEADER)
    return value if isinstance(value, str) and _UUID.fullmatch(value) else fallback


def parse_origin_secrets(value: str) -> tuple[str, ...]:
    """Wartość parametru SSM: jeden sekret albo dwa w osobnych liniach (na czas rotacji, runbook Cloudflare krok 7)."""
    secrets = tuple(line.strip() for line in value.splitlines() if line.strip())
    if not 1 <= len(secrets) <= 2:
        raise ValueError(f"parametr X-Origin-Verify musi mieć 1 albo 2 niepuste linie, ma {len(secrets)}")
    return secrets


def is_direct_invoke(event: dict) -> bool:
    """Wywołanie przez API Lambdy (IAM), z pominięciem API Gateway — np. test dymny wydania (ADR-0023).

    Zdarzenia z API Gateway (i z każdego innego wyzwalacza HTTP) mają `requestContext`, którego klient nie może
    usunąć ani podrobić. Bez niego wywołującego uwierzytelnił już IAM (`lambda:InvokeFunction`).
    """
    return "requestContext" not in event


def check_origin(event: dict, secrets: tuple[str, ...]) -> None:
    if is_direct_invoke(event):
        return
    value = (event.get("headers") or {}).get(ORIGIN_HEADER)
    if not isinstance(value, str) or not value:
        raise Rejected("ORIGIN_NOT_ALLOWED")
    given = value.encode("utf-8")
    # Porównanie w stałym czasie z każdym sekretem (bez wczesnego wyjścia), żeby czas odpowiedzi nie zdradzał sekretu.
    matches = [hmac.compare_digest(given, secret.encode("utf-8")) for secret in secrets]
    if not any(matches):
        raise Rejected("ORIGIN_NOT_ALLOWED")


def parse_text(event: dict) -> str:
    """Pole `text` z ciała zgodnego z `evaluate-request.v1.schema.json` (obiekt z jednym polem, niepusty string)."""
    raw = event.get("body") or ""
    try:
        if event.get("isBase64Encoded"):
            raw = base64.b64decode(raw).decode("utf-8")
        payload = json.loads(raw)
    except (ValueError, TypeError):  # JSONDecodeError i UnicodeDecodeError dziedziczą po ValueError
        raise Rejected("INVALID_BODY") from None
    if not isinstance(payload, dict) or set(payload) != {"text"}:
        raise Rejected("INVALID_BODY")
    text = payload["text"]
    if not isinstance(text, str) or not text:
        raise Rejected("INVALID_BODY")
    return text


def check_length(text: str, max_chars: int) -> None:
    """Limit w punktach kodowych Unicode, jak len() (kontrakt C1, AGENTS.md zasada 6)."""
    if len(text) > max_chars:
        raise Rejected("TEXT_TOO_LONG", {"char_count": len(text), "max_chars": max_chars})


def normalize(text: str) -> str:
    """Reguła normalizacji v1 (ADR-0026); tekst pusty po normalizacji albo z osieroconym surogatem → 400."""
    try:
        return normalize_text(text)
    except TextNormalizationError:
        raise Rejected("INVALID_BODY") from None


def check_tokens(text: str, nlp: Language) -> int:
    """Liczba tokenów z samego tokenizatora — bez pełnej analizy spaCy."""
    tokens = count_tokens(text, nlp)
    if tokens < MIN_TOKENS:
        raise Rejected("TEXT_TOO_SHORT", {"token_count": tokens, "min_tokens": MIN_TOKENS})
    return tokens


class LanguageDetector:
    """py3langid (97 języków, model ~4 MB). Kod ISO 639-1 języka o największym prawdopodobieństwie."""

    def __init__(self) -> None:
        from py3langid.langid import MODEL_FILE, LanguageIdentifier

        self._identifier = LanguageIdentifier.from_model_file(MODEL_FILE)

    def detect(self, text: str) -> str:
        return self._identifier.classify(text)[0]


def check_language(text: str, detector: LanguageDetector) -> str:
    language = detector.detect(text)
    if language != POLISH:
        raise Rejected("TEXT_NOT_POLISH", {"detected_language": language})
    return language
