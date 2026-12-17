"""Lambda inference: tekst → cechy (detector_features) → XGBoost → ocena AI vs człowiek.

Faza INIT (kod na poziomie modułu) wykonuje się raz na środowisko wykonawcze:
ładuje spaCy i detektor języka, pobiera model championa z S3 (MODEL_URI) i go weryfikuje (ADR-0012),
czyta sekret X-Origin-Verify z SSM Parameter Store (nie ze zmiennej środowiskowej — etap IV, 6.2).
Faza INVOKE (`handler`) wykonuje się przy każdym zapytaniu: najpierw tanie kontrole wejścia (`app.checks`),
dopiero potem pełna analiza spaCy.

Zasady (AGENTS.md, ADR-0004, ADR-0006):
- w zmiennych globalnych tylko dane tylko do odczytu (modele) — nigdy dane zapytań,
- nie logujemy surowego tekstu klienta, tylko jego długość i hash,
- twardy limit długości wejścia.
"""

import json
import os
import time
import uuid
from pathlib import Path

# ---------- INIT: raz na środowisko wykonawcze ----------
_t0 = time.perf_counter()
from detector_features import DEFAULT_SPACY_MODEL, FEATURE_SCHEMA_VERSION, extract, load_nlp  # noqa: E402 — importy mierzone
from detector_features.text import sha256_hex  # noqa: E402

from app import artifact, checks  # noqa: E402

IMPORT_SECONDS = round(time.perf_counter() - _t0, 3)

SPACY_MODEL = os.environ.get("SPACY_MODEL", DEFAULT_SPACY_MODEL)
MODEL_URI = os.environ["MODEL_URI"]  # brak = błąd init; Lambda bez modelu nie powinna przyjmować ruchu
ORIGIN_VERIFY_PARAM = os.environ["ORIGIN_VERIFY_PARAM"]  # nazwa parametru SSM; brak = błąd init (fail-closed)
MAX_TEXT_CHARS = int(os.environ.get("MAX_TEXT_CHARS", "20000"))
SHAP_METHOD = os.environ.get("SHAP_METHOD", "exact")  # ADR-0016

_t0 = time.perf_counter()
NLP = load_nlp(SPACY_MODEL)
SPACY_LOAD_SECONDS = round(time.perf_counter() - _t0, 3)

_t0 = time.perf_counter()
MODEL = artifact.load(
    MODEL_URI,
    spacy_model=SPACY_MODEL,
    spacy_model_version=NLP.meta.get("version", "unknown"),
    workdir=Path(os.environ.get("MODEL_WORKDIR", "/tmp/model")),
    shap_method=SHAP_METHOD,
)
MODEL_LOAD_SECONDS = round(time.perf_counter() - _t0, 3)

_t0 = time.perf_counter()
LANGUAGE = checks.LanguageDetector()
LANGUAGE_LOAD_SECONDS = round(time.perf_counter() - _t0, 3)


def _load_origin_secrets() -> tuple[str, ...]:
    import boto3  # jest w obrazie bazowym Lambdy

    parameter = boto3.client("ssm").get_parameter(Name=ORIGIN_VERIFY_PARAM, WithDecryption=True)
    return checks.parse_origin_secrets(parameter["Parameter"]["Value"])


ORIGIN_SECRETS = _load_origin_secrets()

INIT_SECONDS = round(IMPORT_SECONDS + SPACY_LOAD_SECONDS + MODEL_LOAD_SECONDS + LANGUAGE_LOAD_SECONDS, 3)

print(json.dumps({
    "event": "init",
    "model_version": MODEL.version,
    "feature_schema_version": FEATURE_SCHEMA_VERSION,
    "spacy_model": SPACY_MODEL,
    "trained_with_xgboost": MODEL.metadata.get("xgboost_version"),
    "shap_method": MODEL.shap_method,
    "ood_top_features_source": MODEL.top_features_source,
    "import_seconds": IMPORT_SECONDS,
    "spacy_load_seconds": SPACY_LOAD_SECONDS,
    "model_load_seconds": MODEL_LOAD_SECONDS,
    "language_load_seconds": LANGUAGE_LOAD_SECONDS,
    "origin_secret_count": len(ORIGIN_SECRETS),  # tylko liczba — nigdy wartość
}))

# True tylko dla pierwszego wywołania w danym środowisku (cold start).
_is_cold = True


def _response(status: int, body: dict, content_type: str = "application/json; charset=utf-8") -> dict:
    return {
        "statusCode": status,
        "headers": {"content-type": content_type},
        "body": json.dumps(body, ensure_ascii=False),
    }


def _problem(code: str, request_id: str, **details) -> dict:
    body = checks.problem(code, request_id, **details)
    return _response(body["status"], body, checks.PROBLEM_CONTENT_TYPE)


def handler(event, context):
    global _is_cold
    cold_start = _is_cold
    _is_cold = False
    lambda_request_id = getattr(context, "aws_request_id", None) or str(uuid.uuid4())
    request_id = checks.request_id(event, lambda_request_id)

    # Kontrole od najtańszej (etap IV, 6.2 kroki 1–4); żadna nie uruchamia pełnej analizy spaCy.
    try:
        checks.check_origin(event, ORIGIN_SECRETS)
        text = checks.parse_text(event)
        checks.check_length(text, MAX_TEXT_CHARS)
        text = checks.normalize(text)
        token_count = checks.check_tokens(text, NLP)
        checks.check_language(text, LANGUAGE)
    except checks.Rejected as rejected:
        # Log bez treści tekstu (ADR-0006): kod odrzucenia i liczby z odpowiedzi.
        print(json.dumps({
            "event": "reject",
            "code": rejected.code,
            "status": rejected.status,
            **rejected.details,
            "direct_invoke": checks.is_direct_invoke(event),
            "request_id": request_id,
            "lambda_request_id": lambda_request_id,
        }))
        return _problem(rejected.code, request_id, **rejected.details)

    text_sha256 = sha256_hex(text)  # tekst już znormalizowany → text_sha256 z ADR-0026
    started = time.perf_counter()
    try:
        prediction = MODEL.predict(extract(text, NLP))
    except Exception as exc:  # noqa: BLE001 — log bez treści tekstu, klient dostaje 500
        print(json.dumps({
            "event": "error",
            "error_type": type(exc).__name__,
            "text_sha256": text_sha256,
            "request_id": request_id,
            "lambda_request_id": lambda_request_id,
        }))
        return _problem("INTERNAL", request_id)
    processing_ms = round((time.perf_counter() - started) * 1000, 1)

    result = {
        "label": prediction.label,
        "ai_probability": round(prediction.ai_probability, 4),
        "threshold": MODEL.threshold,
        "out_of_distribution": prediction.out_of_distribution,
        "ood_features": list(prediction.ood_features),
        "explanation": {
            "method": f"shap_{MODEL.shap_method}",
            "base_value": round(prediction.base_value, 4),
            "top_features": [
                {"feature": c.feature, "value": round(c.value, 4), "shap": round(c.shap, 4), "towards": c.towards}
                for c in prediction.top_contributions
            ],
        },
        "model_version": MODEL.version,
        "feature_schema_version": FEATURE_SCHEMA_VERSION,
        "timing": {
            "cold_start": cold_start,
            "init_seconds": INIT_SECONDS if cold_start else None,
            "processing_ms": processing_ms,
        },
    }

    # Log bez treści tekstu (ADR-0006): hash, długość, wynik, czasy.
    print(json.dumps({
        "event": "evaluate",
        "text_sha256": text_sha256,
        "chars": len(text),
        "token_count": token_count,
        "label": prediction.label,
        "ai_probability": result["ai_probability"],
        "out_of_distribution": prediction.out_of_distribution,
        "ood_feature_count": len(prediction.ood_features),
        "model_version": MODEL.version,
        "cold_start": cold_start,
        "init_seconds": INIT_SECONDS if cold_start else None,
        "processing_ms": processing_ms,
        "shap_ms": round(prediction.shap_ms, 1),
        "shap_method": MODEL.shap_method,
        "top_features": [c.feature for c in prediction.top_contributions],
        "request_id": request_id,
        "lambda_request_id": lambda_request_id,
    }))

    return _response(200, result)
