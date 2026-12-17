"""Lambda inference: tekst → cechy (detector_features) → XGBoost → ocena według kontraktu 1.1 (contracts/inference).

Faza INIT (kod na poziomie modułu) wykonuje się raz na środowisko wykonawcze:
ładuje spaCy i detektor języka, pobiera model championa z S3 (MODEL_URI) i go weryfikuje — także względem
MODEL_SHA256, skrótu checksums.json zapisanego w konfiguracji wersji (ADR-0012, ADR-0023),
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
from datetime import UTC, datetime
from pathlib import Path

import numpy as np

# ---------- INIT: raz na środowisko wykonawcze ----------
_t0 = time.perf_counter()
from detector_features import (  # noqa: E402 — importy mierzone
    DEFAULT_SPACY_MODEL,
    FEATURE_SCHEMA_VERSION,
    features_from_parsed,
    load_nlp,
    parse_doc,
)
from detector_features.text import TextNormalizationError, normalize_text, sha256_hex  # noqa: E402
from detector_features.windows import (  # noqa: E402
    WHOLE_MODE_MAX_TOKENS,
    parse_windows,
    plan_windows,
    sentence_token_counts,
)

from app import artifact, checks, inference_log  # noqa: E402

IMPORT_SECONDS = round(time.perf_counter() - _t0, 3)

SPACY_MODEL = os.environ.get("SPACY_MODEL", DEFAULT_SPACY_MODEL)
MODEL_URI = os.environ["MODEL_URI"]  # brak = błąd init; Lambda bez modelu nie powinna przyjmować ruchu
MODEL_SHA256 = os.environ["MODEL_SHA256"]  # skrót checksums.json; ustawia procedura wydania (ADR-0023); brak = błąd init
ORIGIN_VERIFY_PARAM = os.environ["ORIGIN_VERIFY_PARAM"]
INFERENCE_LOG_QUEUE_URL = os.environ["INFERENCE_LOG_QUEUE_URL"]  # kolejka inference-log (WF-C-16); brak = błąd init  # nazwa parametru SSM; brak = błąd init (fail-closed)
MAX_TEXT_CHARS = int(os.environ.get("MAX_TEXT_CHARS", "20000"))
SHAP_METHOD = os.environ.get("SHAP_METHOD", "exact")  # ADR-0016

_t0 = time.perf_counter()
NLP = load_nlp(SPACY_MODEL)
SPACY_LOAD_SECONDS = round(time.perf_counter() - _t0, 3)

_t0 = time.perf_counter()
MODEL = artifact.load(
    MODEL_URI,
    model_sha256=MODEL_SHA256,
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
INFERENCE_LOG = inference_log.Sender(INFERENCE_LOG_QUEUE_URL, inference_log.sqs_client())

INIT_SECONDS = round(IMPORT_SECONDS + SPACY_LOAD_SECONDS + MODEL_LOAD_SECONDS + LANGUAGE_LOAD_SECONDS, 3)

print(json.dumps({
    "event": "init",
    "model_version": MODEL.version,
    "feature_schema_version": FEATURE_SCHEMA_VERSION,
    "spacy_model": SPACY_MODEL,
    "trained_with_xgboost": MODEL.metadata.get("xgboost_version"),
    "shap_method": MODEL.shap_method,
    "calibration": MODEL.calibration.method,
    "human_max": MODEL.thresholds.human_max,
    "ai_min": MODEL.thresholds.ai_min,
    "ood_min_features": MODEL.ood_min_features,
    "import_seconds": IMPORT_SECONDS,
    "spacy_load_seconds": SPACY_LOAD_SECONDS,
    "model_load_seconds": MODEL_LOAD_SECONDS,
    "language_load_seconds": LANGUAGE_LOAD_SECONDS,
    "origin_secret_count": len(ORIGIN_SECRETS),  # tylko liczba — nigdy wartość
}))

SCHEMA_VERSION = "1.1"
DECIMALS = 6  # zaokrąglenie liczb w odpowiedzi; I5 i I7 liczone już na wartościach zaokrąglonych

# Część `model` odpowiedzi jest stała dla środowiska wykonawczego.
MODEL_INFO = {
    "version": MODEL.version,
    "feature_schema_version": FEATURE_SCHEMA_VERSION,
    "spacy_model": f"{SPACY_MODEL}-{NLP.meta.get('version', 'unknown')}",
    "calibration": {"calibrated": MODEL.calibration.calibrated, "method": MODEL.calibration.method},
    "thresholds": {
        "human_max": MODEL.thresholds.human_max,
        "ai_min": MODEL.thresholds.ai_min,
        "policy": MODEL.thresholds.policy,
    },
    "ood_min_features": MODEL.ood_min_features,
}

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
    received = time.perf_counter()
    created_at = inference_log.timestamp(datetime.now(UTC))  # czas przyjęcia; ten sam przy ponowieniu wysyłki
    lambda_request_id = getattr(context, "aws_request_id", None) or str(uuid.uuid4())
    request_id = checks.request_id(event, lambda_request_id)
    # Testy dymne wydania (wywołanie bezpośrednie przez IAM) to nie ruch klientów — nie trafiają do inference-log.
    log_to_queue = not checks.is_direct_invoke(event)

    # Kontrole od najtańszej (etap IV, 6.2 kroki 1–4); żadna nie uruchamia pełnej analizy spaCy.
    text = token_count = None
    try:
        checks.check_origin(event, ORIGIN_SECRETS)
        text = checks.parse_text(event)
        checks.check_length(text, MAX_TEXT_CHARS)
        text = checks.normalize(text)
        token_count = checks.check_tokens(text, NLP)
        checks.check_language(text, LANGUAGE)
    except checks.Rejected as rejected:
        if log_to_queue and rejected.code in inference_log.LOGGED_REJECTIONS:
            _log_rejection(rejected, text, token_count, request_id=request_id, created_at=created_at,
                           cold_start=cold_start, processing_ms=(time.perf_counter() - received) * 1000)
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
        doc = NLP(text)  # jedyna pełna analiza spaCy w żądaniu; okna to wycinki tej analizy
        sentence_tokens = sentence_token_counts(doc)
        if token_count <= WHOLE_MODE_MAX_TOKENS:
            mode, window_count = "whole", 1
            prediction = MODEL.predict(features_from_parsed(parse_doc(doc)))
        else:  # WF-C-05, U-30: okna ok. 300 tokenów z krokiem ok. 150, na granicach zdań
            windows = plan_windows(sentence_tokens)
            mode, window_count = "windows", len(windows)
            features = np.vstack([features_from_parsed(parsed) for parsed in parse_windows(doc, windows)])
            prediction = MODEL.predict_windows(features, [w.token_count for w in windows])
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

    result = _evaluation(prediction, request_id, mode=mode, token_count=token_count, char_count=len(text),
                         sentence_count=max(1, len(sentence_tokens)))
    result["timing"] = {
        "processing_ms": processing_ms,
        "cold_start": cold_start,
        "init_seconds": INIT_SECONDS if cold_start else None,  # pole spoza schematu (tolerant reader), do pomiarów
    }

    # Log bez treści tekstu (ADR-0006): hash, długość, wynik, czasy.
    document = result["document"]
    print(json.dumps({
        "event": "evaluate",
        "text_sha256": text_sha256,
        "chars": document["char_count"],
        "token_count": token_count,
        "mode": document["mode"],
        "window_count": window_count,
        "logit": document["logit"],
        "ai_probability": document["ai_probability"],
        "category": document["category"],
        "out_of_distribution": document["out_of_distribution"],
        "ood_feature_count": len(document["ood_features"]),
        "model_version": MODEL.version,
        "cold_start": cold_start,
        "init_seconds": INIT_SECONDS if cold_start else None,
        "processing_ms": processing_ms,
        "shap_ms": round(prediction.shap_ms, 1),
        "shap_method": MODEL.shap_method,
        "top_features": [c.name for c in prediction.top_contributions],
        "request_id": request_id,
        "lambda_request_id": lambda_request_id,
    }))

    if log_to_queue:
        INFERENCE_LOG.send(inference_log.evaluation_message(
            result, created_at=created_at, text_sha256=text_sha256, features=prediction.features,
            window_count=window_count, cold_start=cold_start,
        ))
    return _response(200, result)


def _log_rejection(rejected, text: str | None, token_count: int | None, **fields) -> None:
    """Odrzucenie tekstu klienta do inference-log: hash i długość tekstu znormalizowanego (normalization.v1)."""
    if rejected.code == "TEXT_TOO_LONG":
        # Limit długości działa przed normalizacją (tani), więc tekst normalizujemy dopiero na potrzeby logu.
        try:
            text = normalize_text(text)
        except TextNormalizationError:
            return  # tekst bez hasha nie trafia do logu
    else:
        token_count = rejected.details.get("token_count", token_count)
    INFERENCE_LOG.send(inference_log.rejection_message(
        error_code=rejected.code,
        model_version=MODEL.version,
        feature_schema_version=FEATURE_SCHEMA_VERSION,
        text_sha256=sha256_hex(text),
        char_count=len(text),
        token_count=token_count,
        **fields,
    ))


def _evaluation(prediction, request_id: str, *, mode: str, token_count: int, char_count: int, sentence_count: int) -> dict:
    """Odpowiedź 200 kontraktu 1.1 (bez `timing`)."""
    logit = round(prediction.logit, DECIMALS)
    probability = round(prediction.ai_probability, DECIMALS)
    base_value = round(prediction.base_value, DECIMALS)
    top = [
        {"name": c.name, "value": round(c.value, DECIMALS), "shap": round(c.shap, DECIMALS), "percentile": c.percentile}
        for c in prediction.top_contributions
    ]
    # Reszta liczona z wartości zaokrąglonych, więc I7 (base + Σ top + reszta = logit) zachodzi dokładnie.
    rest = round(logit - base_value - sum(f["shap"] for f in top), DECIMALS)
    return {
        "schema_version": SCHEMA_VERSION,
        "request_id": request_id,
        "model": MODEL_INFO,
        "document": {
            "mode": mode,
            "token_count": token_count,
            "char_count": char_count,
            "sentence_count": sentence_count,
            "logit": logit,
            "ai_probability": probability,
            "category": MODEL.thresholds.category(probability),  # I5 na wartości z odpowiedzi
            "out_of_distribution": prediction.out_of_distribution,
            "ood_features": [
                # bez zaokrąglania: wartość tuż za p99 nie może po zaokrągleniu „wrócić” do zakresu
                {"name": f.name, "value": f.value, "p1": f.p1, "p99": f.p99}
                for f in prediction.ood_features
            ],
        },
        "explanation": {
            "method": f"shap_{MODEL.shap_method}",
            "scale": "log_odds",
            "base_value": base_value,
            "top_features": top,
            "rest_shap_sum": rest,
        },
    }
