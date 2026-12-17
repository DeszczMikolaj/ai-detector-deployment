"""Testy inference: weryfikacja artefaktu (ADR-0012, ADR-0023), kalibracja i progi (ADR-0028), kontrakt API 1.1.

Artefakt testowy: mały model na losowych danych, profil jak w train.py i metadata.json z fikstury kontraktu
`contracts/pipeline/fixtures/model-metadata/v1.1-import.json` (albo starszy kształt v1).
"""

from __future__ import annotations

import hashlib
import importlib
import importlib.metadata
import importlib.util
import json
import shutil
import sys
from pathlib import Path

import numpy as np
import pytest
import xgboost as xgb

from app import artifact
from detector_features import DEFAULT_SPACY_MODEL, FEATURE_NAMES, FEATURE_SCHEMA_VERSION, N_FEATURES

HAS_SPACY_MODEL = importlib.util.find_spec(DEFAULT_SPACY_MODEL) is not None
SPACY_MODEL_VERSION = importlib.metadata.version(DEFAULT_SPACY_MODEL) if HAS_SPACY_MODEL else "3.8.0"
needs_spacy_model = pytest.mark.skipif(not HAS_SPACY_MODEL, reason=f"brak modelu {DEFAULT_SPACY_MODEL}")

CONTRACTS = Path(__file__).resolve().parents[3] / "contracts"
# Tekst kontrolny testów dymnych: polski, ponad 300 tokenów (kontrola TEXT_TOO_SHORT).
TEXT = (CONTRACTS / "inference" / "smoke-text.txt").read_text(encoding="utf-8")


def _sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


PROFILE_LEVELS = (1, 5, 25, 50, 75, 95, 99)  # jak PROFILE_PERCENTILES w train.py


def metadata_v1_1() -> dict:
    """metadata.json v1.1 z fikstury kontraktu, z wersjami dopasowanymi do środowiska testów."""
    path = CONTRACTS / "pipeline" / "fixtures" / "model-metadata" / "v1.1-import.json"
    metadata = json.loads(path.read_text(encoding="utf-8"))
    metadata["spacy"].update(model=DEFAULT_SPACY_MODEL, model_version=SPACY_MODEL_VERSION)
    metadata["xgboost_version"] = xgb.__version__
    return metadata


def metadata_v1() -> dict:
    """Kształt metadanych artefaktu v1 (train.py sprzed ADR-0028): bez kalibracji, progów i m."""
    return {
        "feature_schema_version": FEATURE_SCHEMA_VERSION,
        "feature_names": list(FEATURE_NAMES),
        "spacy": {"version": "3.8.13", "model": DEFAULT_SPACY_MODEL, "model_version": SPACY_MODEL_VERSION},
        "xgboost_version": xgb.__version__,
        "decision_threshold": 0.5,
        "label_meaning": {"0": "human", "1": "ai"},
    }


def write_artifact(directory: Path, *, seed: int = 0, metadata: dict | None = None) -> Path:
    directory.mkdir(parents=True, exist_ok=True)
    rng = np.random.default_rng(seed)
    X = rng.normal(size=(400, N_FEATURES))
    y = (X[:, 4] + 0.5 * X[:, 0] > 0).astype(int)  # model zależy głównie od cech 4 i 0

    booster = xgb.train({"objective": "binary:logistic", "max_depth": 3, "seed": seed}, xgb.DMatrix(X, label=y), num_boost_round=20)
    booster.save_model(directory / "model.ubj")

    profile = {
        "schema_version": FEATURE_SCHEMA_VERSION,
        "n_samples": len(X),
        "features": {
            name: {f"p{q}": float(np.percentile(X[:, j], q)) for q in PROFILE_LEVELS}
            for j, name in enumerate(FEATURE_NAMES)
        },
    }
    (directory / "feature_profile.json").write_text(json.dumps(profile), encoding="utf-8")
    (directory / "metadata.json").write_text(json.dumps(metadata or metadata_v1_1()), encoding="utf-8")

    checksums = {name: _sha256(directory / name) for name in artifact.ARTIFACT_FILES}
    (directory / "checksums.json").write_text(json.dumps(checksums), encoding="utf-8")
    return directory


def load(directory: Path, **kwargs) -> artifact.ModelArtifact:
    """Ładuje artefakt z MODEL_SHA256 równym skrótowi jego checksums.json (jak po wydaniu)."""
    kwargs.setdefault("model_sha256", _sha256(directory / "checksums.json"))
    return artifact.load(str(directory), spacy_model=DEFAULT_SPACY_MODEL, spacy_model_version=SPACY_MODEL_VERSION, **kwargs)


def rewrite_json(directory: Path, name: str, change) -> None:
    """Zmienia plik JSON artefaktu i aktualizuje sumę — testuje walidację treści, nie sum."""
    path = directory / name
    data = json.loads(path.read_text(encoding="utf-8"))
    change(data)
    path.write_text(json.dumps(data), encoding="utf-8")
    sums = json.loads((directory / "checksums.json").read_text(encoding="utf-8"))
    sums[name] = _sha256(path)
    (directory / "checksums.json").write_text(json.dumps(sums), encoding="utf-8")


@pytest.fixture
def model_dir(tmp_path: Path) -> Path:
    return write_artifact(tmp_path / "models" / "v7")


# ---------- weryfikacja artefaktu ----------


def test_valid_artifact_loads(model_dir):
    model = load(model_dir)
    assert model.version == "v7"
    assert model.calibration == artifact.Calibration("platt", -1.12, 0.08)
    assert (model.thresholds.human_max, model.thresholds.ai_min) == (0.351, 0.598)
    assert model.ood_min_features == 4
    assert list(model.profile_levels) == list(PROFILE_LEVELS)


def test_other_model_sha256_is_rejected(model_dir):
    with pytest.raises(artifact.ArtifactError, match="MODEL_SHA256"):
        load(model_dir, model_sha256="0" * 64)


def test_tampered_model_is_rejected(model_dir):
    with (model_dir / "model.ubj").open("ab") as f:
        f.write(b"\0")
    with pytest.raises(artifact.ArtifactError, match="SHA-256"):
        load(model_dir)


def test_missing_file_is_rejected(model_dir):
    (model_dir / "feature_profile.json").unlink()
    with pytest.raises(artifact.ArtifactError, match="Brak pliku"):
        load(model_dir)


def test_unexpected_entry_in_checksums_is_rejected(model_dir):
    sums = json.loads((model_dir / "checksums.json").read_text())
    sums["../../etc/passwd"] = "0" * 64
    (model_dir / "checksums.json").write_text(json.dumps(sums))
    with pytest.raises(artifact.ArtifactError, match="dokładnie"):
        load(model_dir)


def test_other_feature_schema_is_rejected(model_dir):
    rewrite_json(model_dir, "metadata.json", lambda m: m.update(feature_schema_version="1"))
    with pytest.raises(artifact.ArtifactError, match="Schemat cech"):
        load(model_dir)


def test_reordered_features_are_rejected(model_dir):
    rewrite_json(model_dir, "metadata.json", lambda m: m["feature_names"].reverse())
    with pytest.raises(artifact.ArtifactError, match="kolejność"):
        load(model_dir)


def test_other_spacy_model_is_rejected(model_dir):
    rewrite_json(model_dir, "metadata.json", lambda m: m["spacy"].update(model="pl_core_news_lg"))
    with pytest.raises(artifact.ArtifactError, match="trenowano"):
        load(model_dir)


@pytest.mark.parametrize(
    ("change", "match"),
    [
        (lambda m: m["thresholds"].update(human_max=0.6, ai_min=0.598), "human_max < ai_min"),
        (lambda m: m["thresholds"].update(policy=""), "policy"),
        (lambda m: m["calibration"].update(a=0.5), "ujemne"),
        (lambda m: m["calibration"].pop("b"), "calibration.b"),
        (lambda m: m["calibration"].update(method="isotonic"), "kalibracji"),
        (lambda m: m.update(ood_min_features=0), "ood_min_features"),
        (lambda m: m.update(ood_min_features=N_FEATURES + 1), "ood_min_features"),
        (lambda m: m.pop("thresholds"), "brak pola"),
        (lambda m: m.update(schema_version="2.0"), "wersja schematu"),
        (lambda m: m.update(label_meaning={"0": "ai", "1": "human"}), "label_meaning"),
    ],
)
def test_inconsistent_metadata_is_rejected(model_dir, change, match):
    rewrite_json(model_dir, "metadata.json", change)
    with pytest.raises(artifact.ArtifactError, match=match):
        load(model_dir)


def test_profile_without_p99_is_rejected(model_dir):
    rewrite_json(model_dir, "feature_profile.json", lambda p: [f.pop("p99") for f in p["features"].values()])
    with pytest.raises(artifact.ArtifactError, match="p99"):
        load(model_dir)


# ---------- pobieranie z S3 ----------


class FakeS3:
    def __init__(self, source: Path):
        self.source = source
        self.requested: list[tuple[str, str]] = []

    def download_file(self, bucket, key, filename):
        self.requested.append((bucket, key))
        shutil.copy(self.source / key.rsplit("/", 1)[-1], filename)


def test_fetch_from_s3_downloads_only_known_files(model_dir, tmp_path):
    s3 = FakeS3(model_dir)
    model = artifact.load(
        "s3://bucket/models/v7/",
        model_sha256=_sha256(model_dir / "checksums.json"),
        spacy_model=DEFAULT_SPACY_MODEL,
        spacy_model_version=SPACY_MODEL_VERSION,
        workdir=tmp_path / "download",
        s3_client=s3,
    )
    assert model.version == "v7"
    assert sorted(key for _, key in s3.requested) == sorted(
        f"models/v7/{name}" for name in ("checksums.json", *artifact.ARTIFACT_FILES)
    )
    assert {bucket for bucket, _ in s3.requested} == {"bucket"}


# ---------- predykcja, kalibracja, kategorie, OOD ----------


def _margin(model_dir: Path, x: np.ndarray) -> float:
    booster = xgb.Booster(model_file=str(model_dir / "model.ubj"))
    return float(booster.predict(xgb.DMatrix(x.reshape(1, -1)), output_margin=True)[0])


def test_prediction_is_platt_calibrated_margin(model_dir):
    model = load(model_dir)
    x = np.zeros(N_FEATURES)
    x[4] = 1.0
    margin = _margin(model_dir, x)
    pred = model.predict(x)
    assert pred.logit == pytest.approx(margin, abs=1e-5)
    assert pred.ai_probability == pytest.approx(1 / (1 + np.exp(-1.12 * margin + 0.08)), abs=1e-6)
    assert pred.category == model.thresholds.category(pred.ai_probability)


@pytest.mark.parametrize(
    ("probability", "category"),
    [(0.0, "human_style"), (0.351, "human_style"), (0.3511, "ambiguous"), (0.5979, "ambiguous"), (0.598, "ai_style"), (1.0, "ai_style")],
)
def test_category_from_thresholds(model_dir, probability, category):
    assert load(model_dir).thresholds.category(probability) == category  # I5, granice włącznie


def test_platt_is_stable_for_extreme_margins():
    platt = artifact.Calibration("platt", -1.12, 0.08)
    assert platt.probability(1e4) == pytest.approx(1.0)
    assert platt.probability(-1e4) == pytest.approx(0.0)


def test_v1_artifact_is_uncalibrated_with_single_threshold(tmp_path):
    model_dir = write_artifact(tmp_path / "models" / "v1", metadata=metadata_v1())
    model = load(model_dir)
    assert not model.calibration.calibrated
    assert model.ood_min_features == artifact.LEGACY_OOD_MIN_FEATURES
    assert model.thresholds.human_max < model.thresholds.ai_min  # niezmiennik kontraktu
    x = np.zeros(N_FEATURES)
    x[4] = 1.0
    pred = model.predict(x)
    # bez kalibracji p = sigmoid(margines) — ten sam wynik co binary:logistic artefaktu v1
    expected = float(xgb.Booster(model_file=str(model_dir / "model.ubj")).predict(xgb.DMatrix(x.reshape(1, -1)))[0])
    assert pred.ai_probability == pytest.approx(expected, abs=1e-6)
    assert model.thresholds.category(0.5) == "human_style"
    assert model.thresholds.category(0.5000001) == "ai_style"  # kategorie jak przy jednym progu 0,5


def test_typical_sample_is_not_ood(model_dir):
    pred = load(model_dir).predict(np.zeros(N_FEATURES))
    assert not pred.out_of_distribution
    assert pred.ood_features == ()


@pytest.mark.parametrize(("outside", "flag"), [(3, False), (4, True)])
def test_ood_flag_needs_m_features_out_of_range(model_dir, outside, flag):
    model = load(model_dir)  # m = 4 z metadata.json (ADR-0028 pkt 5)
    x = np.zeros(N_FEATURES)
    x[:outside] = 100.0
    pred = model.predict(x)
    assert pred.out_of_distribution is flag
    assert [f.name for f in pred.ood_features] == list(FEATURE_NAMES[:outside])
    assert all(f.value > f.p99 > f.p1 for f in pred.ood_features)


def test_explanation_is_top5_by_abs_shap_and_sums_to_logit(model_dir):
    model = load(model_dir)
    x = np.zeros(N_FEATURES)
    x[4], x[0] = 1.5, -0.7
    pred = model.predict(x)

    shap_values = [c.shap for c in pred.top_contributions]
    assert len(shap_values) == 5
    assert [abs(v) for v in shap_values] == sorted((abs(v) for v in shap_values), reverse=True)
    assert pred.top_contributions[0].name == FEATURE_NAMES[4]
    assert pred.base_value + sum(shap_values) + pred.rest_shap_sum == pytest.approx(pred.logit, abs=1e-4)  # I7


def test_percentile_against_training_profile(model_dir):
    model = load(model_dir)
    i = 7
    p1, p50, p99 = (model.profile_points[i][list(PROFILE_LEVELS).index(q)] for q in (1, 50, 99))
    assert model.percentile(i, p50) == 50
    assert model.percentile(i, p1) == 1
    assert model.percentile(i, p99) == 99
    assert model.percentile(i, p1 - 1.0) == 0
    assert model.percentile(i, p99 + 1.0) == 100


def test_approx_shap_method(model_dir):
    model = load(model_dir, shap_method="approx")
    assert len(model.predict(np.zeros(N_FEATURES)).top_contributions) == 5


def test_unknown_shap_method_is_rejected(model_dir):
    with pytest.raises(artifact.ArtifactError, match="Nieznana metoda SHAP"):
        load(model_dir, shap_method="fast")


# ---------- tryb okien (WF-C-05, WF-C-09, U-31) ----------


def test_single_window_equals_whole_prediction(model_dir):
    model = load(model_dir)
    x = np.zeros(N_FEATURES)
    x[4], x[0] = 1.5, -0.7
    whole, windowed = model.predict(x), model.predict_windows(x.reshape(1, -1), [420])
    assert windowed.logit == pytest.approx(whole.logit)
    assert windowed.top_contributions == whole.top_contributions


def test_windows_average_logits_and_shap_by_token_count(model_dir):
    model = load(model_dir)
    X = np.zeros((3, N_FEATURES))
    X[:, 4] = [1.5, -1.0, 0.2]
    tokens = [300, 310, 450]
    pred = model.predict_windows(X, tokens)
    margins = [model.predict(row).logit for row in X]
    assert pred.logit == pytest.approx(np.average(margins, weights=tokens), abs=1e-6)
    assert pred.ai_probability == pytest.approx(model.calibration.probability(pred.logit))
    shap_sum = sum(c.shap for c in pred.top_contributions)
    assert pred.base_value + shap_sum + pred.rest_shap_sum == pytest.approx(pred.logit, abs=1e-4)  # I7
    value_4 = next(c.value for c in pred.top_contributions if c.name == FEATURE_NAMES[4])
    assert value_4 == pytest.approx(np.average(X[:, 4], weights=tokens))  # wartość = średnia ważona okien


def _windows_with_outliers(rows_out: list[list[int]]) -> np.ndarray:
    X = np.zeros((len(rows_out), N_FEATURES))
    for row, features in enumerate(rows_out):
        X[row, features] = 100.0 + row  # większy indeks okna = wartość dalej od zakresu
    return X


@pytest.mark.parametrize(
    ("rows_out", "flag"),
    [
        ([[2, 3, 5, 7], [], [], []], False),  # 1 z 4 okien spełnia regułę (m = 4)
        ([[2, 3, 5, 7], [2, 3, 5, 7], [], []], True),  # połowa okien
        ([[0, 1, 2, 3], [0, 1, 2, 3], [], []], False),  # Token_Count i Char_Length nie liczą się (U-31)
    ],
)
def test_windows_ood_needs_half_of_windows(model_dir, rows_out, flag):
    pred = load(model_dir).predict_windows(_windows_with_outliers(rows_out), [300] * len(rows_out))
    assert pred.out_of_distribution is flag
    if not flag:
        assert pred.ood_features == ()  # lista tylko z okien spełniających regułę, gdy flaga się pali


def test_windows_ood_lists_most_extreme_value_without_length_features(model_dir):
    pred = load(model_dir).predict_windows(_windows_with_outliers([[0, 2, 3, 5, 7], [2, 3, 5, 7, 9]]), [300, 300])
    assert pred.out_of_distribution
    assert [f.name for f in pred.ood_features] == [FEATURE_NAMES[i] for i in (2, 3, 5, 7, 9)]
    assert {f.name: f.value for f in pred.ood_features}[FEATURE_NAMES[2]] == 101.0  # skrajniejsze z dwóch okien


# ---------- handler (kontrakt API) ----------

SECRET = "sekret-testowy"
ORIGIN_PARAM = "/ai-text-detector/inference/origin-verify"
REQUEST_ID = "0193f2c4-7b1e-7c3a-9d2e-5f1a2b3c4e01"
QUEUE_URL = "https://sqs.eu-north-1.amazonaws.com/000000000000/ai-text-detector-inference-log"
SHORT_POLISH = "Wczoraj wieczorem poszedłem do kina. Film był długi, ale bardzo ciekawy i dobrze zagrany. " * 3
ENGLISH = "Yesterday evening I went to the cinema with my friends, and the film was long but very interesting. " * 20


class FakeSsm:
    def __init__(self, value: str):
        self.value = value
        self.calls = []

    def get_parameter(self, **kwargs):
        self.calls.append(kwargs)
        return {"Parameter": {"Value": self.value}}


class FakeSqs:
    def __init__(self):
        self.messages = []  # surowe MessageBody — test WN-10 przeszukuje je jako tekst
        self.fail = False

    def send_message(self, QueueUrl, MessageBody):
        if self.fail:
            raise TimeoutError("sqs niedostępne")
        assert QueueUrl == QUEUE_URL
        self.messages.append(MessageBody)
        return {"MessageId": "m"}

    def sent(self) -> list[dict]:
        return [json.loads(body) for body in self.messages]


@pytest.fixture
def fake_sqs():
    return FakeSqs()


@pytest.fixture
def fake_ssm(monkeypatch, fake_sqs):
    import boto3

    ssm = FakeSsm(SECRET)
    clients = {"ssm": ssm, "sqs": fake_sqs}
    monkeypatch.setattr(boto3, "client", lambda service, **_: clients.get(service) or pytest.fail(service))
    return ssm


def _import_handler(monkeypatch, model_dir: Path):
    monkeypatch.setenv("MODEL_URI", str(model_dir))
    monkeypatch.setenv("MODEL_SHA256", _sha256(model_dir / "checksums.json"))
    monkeypatch.setenv("MAX_TEXT_CHARS", "20000")
    monkeypatch.setenv("ORIGIN_VERIFY_PARAM", ORIGIN_PARAM)
    monkeypatch.setenv("INFERENCE_LOG_QUEUE_URL", QUEUE_URL)
    sys.modules.pop("app.handler", None)
    return importlib.import_module("app.handler")


@pytest.fixture
def handler_module(model_dir, fake_ssm, monkeypatch):
    return _import_handler(monkeypatch, model_dir)


def _event(body, *, secret: str | None = SECRET, request_id: str | None = REQUEST_ID) -> dict:
    """Zdarzenie z API Gateway (payload 2.0): nagłówki małymi literami, `requestContext` obecny."""
    headers = {"content-type": "application/json"}
    if secret is not None:
        headers["x-origin-verify"] = secret
    if request_id is not None:
        headers["x-request-id"] = request_id
    return {
        "headers": headers,
        "requestContext": {"http": {"method": "POST", "path": "/evaluate"}},
        "body": body if isinstance(body, str) else json.dumps(body),
    }


def _direct_event(body) -> dict:
    """Wywołanie przez API Lambdy (test dymny wydania): bez nagłówków i `requestContext`."""
    return {"body": json.dumps(body)}


def _validator(name: str):
    from jsonschema import Draft202012Validator

    schema = json.loads((CONTRACTS / "inference" / name).read_text(encoding="utf-8"))
    return Draft202012Validator(schema, format_checker=Draft202012Validator.FORMAT_CHECKER)


def _problem_validator():
    return _validator("problem.v1.schema.json")


def _contract_violations(body: dict) -> list[str]:
    """Schemat evaluate-response 1.1 + niezmienniki z contracts/tests/invariants.py (I5, I7, I8, tryb, OOD, U-19)."""
    sys.path.insert(0, str(CONTRACTS / "tests"))
    try:
        from invariants import check_response
    finally:
        sys.path.remove(str(CONTRACTS / "tests"))
    errors = [error.message for error in _validator("evaluate-response.v1.schema.json").iter_errors(body)]
    return errors + check_response(body)


def _assert_problem(response: dict, status: int, code: str) -> dict:
    assert response["statusCode"] == status
    assert response["headers"]["content-type"].startswith("application/problem+json")
    body = json.loads(response["body"])
    _problem_validator().validate(body)
    assert body["code"] == code
    return body


class NoAnalysis:
    """Model spaCy, który pozwala tylko na tokenizator — pełna analiza kończy test błędem."""

    def __init__(self, nlp):
        self._nlp = nlp

    def make_doc(self, text):
        return self._nlp.make_doc(text)

    def __call__(self, *_args, **_kwargs):
        pytest.fail("odrzucenie uruchomiło pełną analizę spaCy")


@needs_spacy_model
def test_init_reads_origin_secret_from_ssm(handler_module, fake_ssm):
    assert fake_ssm.calls == [{"Name": ORIGIN_PARAM, "WithDecryption": True}]
    assert handler_module.ORIGIN_SECRETS == (SECRET,)


@needs_spacy_model
def test_handler_returns_contract_1_1_response(handler_module, capsys):
    response = handler_module.handler(_event({"text": TEXT}), None)
    assert response["statusCode"] == 200
    assert response["headers"]["content-type"].startswith("application/json")
    body = json.loads(response["body"])
    assert _contract_violations(body) == []

    assert body["schema_version"] == "1.1"
    assert body["request_id"] == REQUEST_ID
    model = body["model"]
    assert model["version"] == "v7"
    assert model["feature_schema_version"] == FEATURE_SCHEMA_VERSION
    assert model["spacy_model"] == f"{DEFAULT_SPACY_MODEL}-{SPACY_MODEL_VERSION}"
    assert model["calibration"] == {"calibrated": True, "method": "platt"}
    assert (model["thresholds"]["human_max"], model["thresholds"]["ai_min"], model["ood_min_features"]) == (0.351, 0.598, 4)

    document = body["document"]
    assert document["mode"] == "whole"
    assert document["token_count"] == 342  # count_tokens tekstu kontrolnego
    assert document["char_count"] == len(TEXT.strip())
    assert document["sentence_count"] >= 15
    assert body["explanation"]["method"] == "shap_exact"
    assert body["timing"]["cold_start"] is True

    # Test dymny wydania woła Lambdę bezpośrednio (IAM), bez nagłówka X-Origin-Verify (ADR-0023).
    second = json.loads(handler_module.handler(_direct_event({"text": TEXT}), None)["body"])
    assert second["timing"]["cold_start"] is False
    assert second["document"] == document  # determinizm
    assert second["explanation"] == body["explanation"]

    logs = capsys.readouterr().out
    assert "Karpacza" not in logs  # surowy tekst nigdy nie trafia do logów (ADR-0006)
    assert SECRET not in logs


@needs_spacy_model
def test_handler_serves_uncalibrated_v1_artifact(tmp_path, fake_ssm, monkeypatch):
    handler = _import_handler(monkeypatch, write_artifact(tmp_path / "models" / "v1", metadata=metadata_v1()))
    body = json.loads(handler.handler(_event({"text": TEXT}), None)["body"])
    assert _contract_violations(body) == []  # m.in. U-19: ai_probability = sigmoid(logit)
    assert body["model"]["calibration"] == {"calibrated": False, "method": "none"}
    assert body["document"]["category"] in {"human_style", "ai_style"}  # jeden próg 0,5 — bez „ambiguous”


class CountingNlp:
    """Liczy pełne analizy spaCy (tokenizator `make_doc` jest dozwolony bez limitu)."""

    def __init__(self, nlp):
        self._nlp = nlp
        self.calls = 0

    def make_doc(self, text):
        return self._nlp.make_doc(text)

    def __call__(self, text):
        self.calls += 1
        return self._nlp(text)


@needs_spacy_model
def test_long_text_is_evaluated_in_windows_with_one_analysis(handler_module, monkeypatch, capsys):
    nlp = CountingNlp(handler_module.NLP)
    monkeypatch.setattr(handler_module, "NLP", nlp)
    long_text = "\n\n".join([TEXT.strip()] * 3)  # ok. 1000 tokenów > 800

    body = json.loads(handler_module.handler(_event({"text": long_text}), None)["body"])
    assert nlp.calls == 1  # jedna analiza spaCy na żądanie; okna to wycinki tej analizy
    assert _contract_violations(body) == []  # m.in. tryb, I5, I7, I8, OOD bez cech długości (U-31)
    assert body["document"]["mode"] == "windows"
    assert body["document"]["token_count"] == 3 * 342

    again = json.loads(handler_module.handler(_event({"text": long_text}), None)["body"])
    assert (again["document"], again["explanation"]) == (body["document"], body["explanation"])  # I10

    log = [json.loads(line) for line in capsys.readouterr().out.splitlines() if '"event": "evaluate"' in line][-1]
    assert log["mode"] == "windows" and log["window_count"] >= 5


@needs_spacy_model
def test_init_requires_model_sha256(model_dir, fake_ssm, monkeypatch):
    monkeypatch.setenv("MODEL_URI", str(model_dir))
    monkeypatch.setenv("ORIGIN_VERIFY_PARAM", ORIGIN_PARAM)
    monkeypatch.setenv("INFERENCE_LOG_QUEUE_URL", QUEUE_URL)
    monkeypatch.delenv("MODEL_SHA256", raising=False)
    sys.modules.pop("app.handler", None)
    with pytest.raises(KeyError, match="MODEL_SHA256"):
        importlib.import_module("app.handler")


@needs_spacy_model
@pytest.mark.parametrize(
    ("event", "status", "code"),
    [
        (_event({"text": TEXT}, secret=None), 403, "ORIGIN_NOT_ALLOWED"),
        (_event({"text": TEXT}, secret="zły-sekret"), 403, "ORIGIN_NOT_ALLOWED"),
        (_event("to nie json"), 400, "INVALID_BODY"),
        (_event(["lista"]), 400, "INVALID_BODY"),
        (_event({"text": 123}), 400, "INVALID_BODY"),
        (_event({"text": ""}), 400, "INVALID_BODY"),
        (_event({"text": "   \n "}), 400, "INVALID_BODY"),
        (_event({"text": TEXT, "lang": "pl"}), 400, "INVALID_BODY"),
        (_event({"text": "a" * 20001}), 413, "TEXT_TOO_LONG"),
        (_event({"text": SHORT_POLISH}), 422, "TEXT_TOO_SHORT"),
        (_event({"text": ENGLISH}), 422, "TEXT_NOT_POLISH"),
    ],
)
def test_handler_rejects_without_spacy_analysis(handler_module, monkeypatch, capsys, event, status, code):
    monkeypatch.setattr(handler_module, "NLP", NoAnalysis(handler_module.NLP))
    monkeypatch.setattr(handler_module, "features_from_parsed", lambda *_: pytest.fail("odrzucenie liczyło cechy"))

    body = _assert_problem(handler_module.handler(event, None), status, code)
    assert body["request_id"] == REQUEST_ID
    assert "Karpacza" not in capsys.readouterr().out


@needs_spacy_model
def test_rejection_details(handler_module):
    from detector_features import count_tokens

    too_long = _assert_problem(handler_module.handler(_event({"text": "a" * 20001}), None), 413, "TEXT_TOO_LONG")
    assert (too_long["char_count"], too_long["max_chars"]) == (20001, 20000)

    too_short = _assert_problem(handler_module.handler(_event({"text": SHORT_POLISH}), None), 422, "TEXT_TOO_SHORT")
    assert too_short["token_count"] == count_tokens(SHORT_POLISH.strip(), handler_module.NLP)  # dokładna liczba
    assert too_short["min_tokens"] == 300

    english = _assert_problem(handler_module.handler(_event({"text": ENGLISH}), None), 422, "TEXT_NOT_POLISH")
    assert english["detected_language"] == "en"


@needs_spacy_model
def test_request_id_falls_back_to_lambda_request_id(handler_module):
    class Context:
        aws_request_id = "6f1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d"

    for request_id in (None, "nie-uuid"):
        response = handler_module.handler(_event("x", request_id=request_id), Context())
        assert _assert_problem(response, 400, "INVALID_BODY")["request_id"] == Context.aws_request_id


@needs_spacy_model
def test_internal_error_is_problem(handler_module, monkeypatch, capsys):
    def broken(*_args):
        raise RuntimeError("błąd liczenia cech")

    monkeypatch.setattr(handler_module, "features_from_parsed", broken)
    body = _assert_problem(handler_module.handler(_event({"text": TEXT}), None), 500, "INTERNAL")
    assert body["request_id"] == REQUEST_ID
    assert "Karpacza" not in capsys.readouterr().out


# ---------- log ocen do SQS inference-log (#48; WF-C-16, WN-10) ----------

MARKER = "Znacznikwnten7q4zx"  # unikalny ciąg: nie może trafić ani do logów, ani do SQS (WN-10)


def _strict(schema):
    """Schemat bez dodatkowych pól (jak test fikstur): producent nie może dokleić np. tekstu klienta."""
    if isinstance(schema, dict):
        out = {k: _strict(v) for k, v in schema.items()}
        if out.get("type") == "object" and "properties" in out and "additionalProperties" not in out:
            out["additionalProperties"] = False
        return out
    if isinstance(schema, list):
        return [_strict(v) for v in schema]
    return schema


def _log_violations(message: dict) -> list[str]:
    from jsonschema import Draft202012Validator

    schema = json.loads((CONTRACTS / "pipeline" / "inference-log.v1.schema.json").read_text(encoding="utf-8"))
    errors = [e.message for e in Draft202012Validator(_strict(schema)).iter_errors(message)]
    sys.path.insert(0, str(CONTRACTS / "tests"))
    try:
        from pipeline_invariants import check_inference_log
    finally:
        sys.path.remove(str(CONTRACTS / "tests"))
    return errors + check_inference_log(message, list(FEATURE_NAMES))


def _with_marker(text: str) -> str:
    return text.replace("Karpacza", f"Karpacza {MARKER}", 1)


@needs_spacy_model
def test_evaluation_is_logged_without_text(handler_module, fake_sqs, capsys):
    from detector_features.text import text_sha256

    text = _with_marker(TEXT)
    body = json.loads(handler_module.handler(_event({"text": text}), None)["body"])
    [message] = fake_sqs.sent()
    assert _log_violations(message) == []
    assert message["request_id"] == body["request_id"] == REQUEST_ID
    assert message["text_sha256"] == text_sha256(text)  # hash tekstu znormalizowanego (normalization.v1)
    assert (message["ai_probability"], message["category"]) == (body["document"]["ai_probability"], body["document"]["category"])
    assert message["top_features"] == [f["name"] for f in body["explanation"]["top_features"]]
    assert (message["window_count"], len(message["features"])) == (1, N_FEATURES)
    assert MARKER not in capsys.readouterr().out and MARKER not in "".join(fake_sqs.messages)  # WN-10


@needs_spacy_model
def test_windows_evaluation_logs_weighted_features(handler_module, fake_sqs):
    handler_module.handler(_event({"text": "\n\n".join([TEXT.strip()] * 3)}), None)
    [message] = fake_sqs.sent()
    assert _log_violations(message) == []
    assert message["window_count"] >= 5


@needs_spacy_model
@pytest.mark.parametrize(
    ("text", "code", "tokens"),
    [
        ("a" * 20001 + f" {MARKER}", "TEXT_TOO_LONG", None),
        (f"{MARKER} " + SHORT_POLISH, "TEXT_TOO_SHORT", "count"),
        (f"{MARKER} " + ENGLISH, "TEXT_NOT_POLISH", "count"),
    ],
)
def test_client_text_rejections_are_logged(handler_module, fake_sqs, capsys, text, code, tokens):
    from detector_features import count_tokens
    from detector_features.text import normalize_text, text_sha256

    handler_module.handler(_event({"text": text}), None)
    [message] = fake_sqs.sent()
    assert _log_violations(message) == []
    assert message["error_code"] == code
    assert message["text_sha256"] == text_sha256(text)
    assert message["char_count"] == len(normalize_text(text))
    expected_tokens = None if tokens is None else count_tokens(normalize_text(text), handler_module.NLP)
    assert message["token_count"] == expected_tokens
    assert MARKER not in capsys.readouterr().out and MARKER not in "".join(fake_sqs.messages)  # WN-10


@needs_spacy_model
@pytest.mark.parametrize(
    "event",
    [
        _direct_event({"text": TEXT}),  # test dymny wydania
        _event({"text": TEXT}, secret="zły"),  # ORIGIN_NOT_ALLOWED
        _event("to nie json"),  # INVALID_BODY
        _event({"text": "   "}),  # pusty po normalizacji — nie ma hasha
    ],
)
def test_not_logged(handler_module, fake_sqs, event):
    handler_module.handler(event, None)
    assert fake_sqs.messages == []


@needs_spacy_model
def test_internal_error_is_not_logged(handler_module, fake_sqs, monkeypatch):
    monkeypatch.setattr(handler_module, "features_from_parsed", lambda *_: (_ for _ in ()).throw(RuntimeError("x")))
    assert handler_module.handler(_event({"text": TEXT}), None)["statusCode"] == 500
    assert fake_sqs.messages == []  # INTERNAL zaburzałby agregaty dryfu (#75)


@needs_spacy_model
def test_queue_failure_does_not_break_response(handler_module, fake_sqs, capsys):
    fake_sqs.fail = True
    assert handler_module.handler(_event({"text": TEXT}), None)["statusCode"] == 200
    assert handler_module.handler(_event({"text": SHORT_POLISH}), None)["statusCode"] == 422
    failures = [json.loads(line) for line in capsys.readouterr().out.splitlines() if "inference_log_failed" in line]
    assert [f["error_code"] for f in failures] == [None, "TEXT_TOO_SHORT"]
