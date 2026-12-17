"""Artefakt modelu championa: pobranie z S3, weryfikacja i załadowanie (ADR-0012, ADR-0023, ADR-0028).

Format artefaktu (etap IV, tab. 15):
    model.ubj             model XGBoost (binary:logistic)
    feature_profile.json  percentyle cech na zbiorze treningowym (flaga OOD, percentyle w wyjaśnieniu)
    metadata.json         od v1.1 według contracts/pipeline/model-metadata.v1.schema.json: wersje, lista cech,
                          kalibracja, progi kategorii, m reguły OOD; v1 — starszy kształt (patrz LEGACY_*)
    checksums.json        SHA-256 trzech plików powyżej; jego własny skrót to MODEL_SHA256 wersji Lambdy

Każda niezgodność kończy się wyjątkiem `ArtifactError`. W Lambdzie oznacza to błąd fazy init,
więc wersja z niepoprawnym modelem nie przyjmie ruchu (ADR-0012, pkt 3).
"""

from __future__ import annotations

import hashlib
import json
import math
import time
from dataclasses import dataclass
from pathlib import Path
from urllib.parse import urlparse

import numpy as np
import xgboost as xgb

from detector_features import FEATURE_NAMES, FEATURE_SCHEMA_VERSION, LENGTH_FEATURES

CHECKSUMS_FILE = "checksums.json"
ARTIFACT_FILES = ("model.ubj", "feature_profile.json", "metadata.json")

# Flaga OOD (WF-C-09, U-09, ADR-0028 pkt 5): co najmniej m cech poza p1–p99 profilu treningu; m z metadata.json.
OOD_LOW, OOD_HIGH = "p1", "p99"
# W trybie okien cechy długości nie liczą się do reguły (okna mają z definicji ok. 300 tokenów, U-31).
LENGTH_FEATURE_MASK = np.array([name in LENGTH_FEATURES for name in FEATURE_NAMES])

# Artefakt v1 (sprzed ADR-0028) nie ma kalibracji, progów ani m. Usługa oceny obsługuje go jako model bez kalibracji
# (U-19: UI pisze „wynik modelu”): p = sigmoid(margines), czyli to samo, co dawał jeden próg 0,5. Kontrakt wymaga
# human_max < ai_min, więc ai_min to najmniejsza liczba większa od 0,5 — kategorie są dokładnie jak przy progu 0,5.
LEGACY_HUMAN_MAX = 0.5
LEGACY_AI_MIN = math.nextafter(0.5, 1.0)
LEGACY_POLICY = "artefakt v1 sprzed ADR-0028: jeden próg 0,5 bez kalibracji (p ≤ 0,5 → human_style, p > 0,5 → ai_style)"
LEGACY_OOD_MIN_FEATURES = 3  # ADR-0007: ≥ 3 cechy poza p1–p99

# Wyjaśnienie wyniku (ADR-0016): top N cech wg |SHAP| dla danej próbki.
# exact = TreeSHAP (dokładny), approx = metoda Saabasa (~5× szybsza, mniej wiarygodna).
SHAP_METHODS = ("exact", "approx")
EXPLAIN_TOP_K = 5


class ArtifactError(RuntimeError):
    """Artefakt jest niekompletny, uszkodzony albo niezgodny z kodem inference."""


# ---------- pobranie ----------


def fetch(uri: str, workdir: Path, s3_client=None) -> Path:
    """Zwraca katalog z plikami artefaktu.

    `s3://bucket/prefix/` — pobiera pliki do `workdir` (w Lambdzie: /tmp).
    Ścieżka lokalna — używa jej bez kopiowania (testy, uruchomienie lokalne).
    """
    if not uri.startswith("s3://"):
        path = Path(uri)
        if not path.is_dir():
            raise ArtifactError(f"Katalog artefaktu nie istnieje: {uri}")
        return path

    parsed = urlparse(uri)
    bucket, prefix = parsed.netloc, parsed.path.lstrip("/")
    if not bucket or not prefix:
        raise ArtifactError(f"Niepoprawny MODEL_URI: {uri}")
    prefix = prefix if prefix.endswith("/") else prefix + "/"

    if s3_client is None:
        import boto3  # jest w obrazie bazowym Lambdy

        s3_client = boto3.client("s3")

    workdir.mkdir(parents=True, exist_ok=True)
    # Pobieramy tylko znane nazwy plików — nic z S3 nie decyduje o ścieżkach zapisu.
    for name in (CHECKSUMS_FILE, *ARTIFACT_FILES):
        s3_client.download_file(bucket, prefix + name, str(workdir / name))
    return workdir


# ---------- weryfikacja ----------


def _sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def verify_artifact_sha256(directory: Path, expected: str) -> None:
    """Skrót checksums.json = MODEL_SHA256 z konfiguracji wersji (ADR-0023): wersja Lambdy jest przypięta do artefaktu."""
    path = directory / CHECKSUMS_FILE
    if not path.is_file():
        raise ArtifactError(f"Brak pliku {CHECKSUMS_FILE}")
    if _sha256(path) != expected:
        raise ArtifactError(f"Skrót {CHECKSUMS_FILE} nie zgadza się z MODEL_SHA256 wersji — inny artefakt niż wydany")


def verify_checksums(directory: Path) -> None:
    try:
        expected = json.loads((directory / CHECKSUMS_FILE).read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise ArtifactError(f"Brak lub błędny {CHECKSUMS_FILE}: {exc}") from exc

    if set(expected) != set(ARTIFACT_FILES):
        raise ArtifactError(f"{CHECKSUMS_FILE} musi opisywać dokładnie {list(ARTIFACT_FILES)}, jest {sorted(expected)}")

    for name in ARTIFACT_FILES:
        path = directory / name
        if not path.is_file():
            raise ArtifactError(f"Brak pliku artefaktu: {name}")
        if _sha256(path) != expected[name]:
            raise ArtifactError(f"Suma SHA-256 pliku {name} nie zgadza się z {CHECKSUMS_FILE}")


def verify_compatibility(metadata: dict, profile: dict, spacy_model: str, spacy_model_version: str) -> None:
    """Model musi pasować do kodu cech i modelu spaCy w obrazie (train/serve skew — ADR-0002)."""
    if str(metadata.get("feature_schema_version")) != FEATURE_SCHEMA_VERSION:
        raise ArtifactError(
            f"Schemat cech modelu v{metadata.get('feature_schema_version')} ≠ v{FEATURE_SCHEMA_VERSION} w obrazie"
        )
    if list(metadata.get("feature_names", [])) != list(FEATURE_NAMES):
        raise ArtifactError("Lista lub kolejność cech w metadata.json różni się od detector_features")
    if str(profile.get("schema_version")) != FEATURE_SCHEMA_VERSION:
        raise ArtifactError("Profil cech ma inną wersję schematu niż obraz")
    if set(profile.get("features", {})) != set(FEATURE_NAMES):
        raise ArtifactError("Profil cech nie opisuje wszystkich cech schematu")

    spacy_meta = metadata.get("spacy", {})
    if spacy_meta.get("model") != spacy_model or spacy_meta.get("model_version") != spacy_model_version:
        raise ArtifactError(
            f"Model trenowano na {spacy_meta.get('model')} {spacy_meta.get('model_version')}, "
            f"a obraz ma {spacy_model} {spacy_model_version}"
        )


# ---------- model ----------


def _logistic(z: float) -> float:
    """1 / (1 + exp(z)) bez przepełnienia dla dużych |z|."""
    if z >= 0:
        e = math.exp(-z)
        return e / (1.0 + e)
    return 1.0 / (1.0 + math.exp(z))


@dataclass(frozen=True)
class Calibration:
    """ADR-0028 pkt 1: platt → p = 1 / (1 + exp(a · margines + b)); none → p = sigmoid(margines)."""

    method: str
    a: float | None = None
    b: float | None = None

    @property
    def calibrated(self) -> bool:
        return self.method != "none"

    def probability(self, margin: float) -> float:
        if self.method == "platt":
            return _logistic(self.a * margin + self.b)
        return _logistic(-margin)


@dataclass(frozen=True)
class Thresholds:
    """Progi kategorii na skalibrowanym p (ADR-0028 pkt 2–4, niezmiennik I5)."""

    human_max: float
    ai_min: float
    policy: str

    def category(self, probability: float) -> str:
        if probability <= self.human_max:
            return "human_style"
        if probability >= self.ai_min:
            return "ai_style"
        return "ambiguous"


def _number(value, name: str) -> float:
    if isinstance(value, bool) or not isinstance(value, (int, float)) or not math.isfinite(value):
        raise ArtifactError(f"metadata.json: {name} musi być liczbą skończoną, jest {value!r}")
    return float(value)


def read_policy(metadata: dict) -> tuple[Calibration, Thresholds, int]:
    """Kalibracja, progi i m z metadata.json (model-metadata.v1); artefakt v1 bez `schema_version` — wartości LEGACY_*."""
    if "schema_version" not in metadata:
        return Calibration("none"), Thresholds(LEGACY_HUMAN_MAX, LEGACY_AI_MIN, LEGACY_POLICY), LEGACY_OOD_MIN_FEATURES

    if not str(metadata["schema_version"]).startswith("1."):
        raise ArtifactError(f"metadata.json: nieobsługiwana wersja schematu {metadata['schema_version']!r}")
    try:
        cal, th, m = metadata["calibration"], metadata["thresholds"], metadata["ood_min_features"]
    except KeyError as exc:
        raise ArtifactError(f"metadata.json: brak pola {exc}") from None

    method = cal.get("method")
    if method == "platt":
        calibration = Calibration("platt", _number(cal.get("a"), "calibration.a"), _number(cal.get("b"), "calibration.b"))
        if calibration.a >= 0:
            # a ≥ 0 odwraca kierunek (wyższy margines = mniej AI) albo spłaszcza wynik do stałej.
            raise ArtifactError(f"metadata.json: calibration.a musi być ujemne, jest {calibration.a}")
    elif method == "none":
        calibration = Calibration("none")
    else:
        raise ArtifactError(f"metadata.json: nieznana metoda kalibracji {method!r}")

    human_max, ai_min = _number(th.get("human_max"), "thresholds.human_max"), _number(th.get("ai_min"), "thresholds.ai_min")
    if not 0.0 <= human_max < ai_min <= 1.0:
        raise ArtifactError(f"metadata.json: wymagane 0 ≤ human_max < ai_min ≤ 1, jest {human_max}, {ai_min}")
    policy = th.get("policy")
    if not isinstance(policy, str) or not policy:
        raise ArtifactError("metadata.json: thresholds.policy musi być niepustym tekstem")

    if isinstance(m, bool) or not isinstance(m, int) or not 1 <= m <= len(FEATURE_NAMES):
        raise ArtifactError(f"metadata.json: ood_min_features musi być liczbą całkowitą 1–{len(FEATURE_NAMES)}, jest {m!r}")
    return calibration, Thresholds(human_max, ai_min, policy), m


@dataclass(frozen=True)
class Contribution:
    name: str
    value: float  # wartość cechy dla próbki
    shap: float  # wkład w log-szansach; > 0 = w stronę AI
    percentile: int  # I9: położenie wartości względem profilu treningu, 0–100


@dataclass(frozen=True)
class OodFeature:
    name: str
    value: float
    p1: float
    p99: float


@dataclass(frozen=True)
class Prediction:
    logit: float  # surowy margines modelu (log-szanse przed kalibracją)
    ai_probability: float
    category: str
    out_of_distribution: bool
    ood_features: tuple[OodFeature, ...]
    base_value: float  # wynik „średni” modelu (log-odds) — punkt odniesienia dla wartości SHAP
    top_contributions: tuple[Contribution, ...]
    rest_shap_sum: float  # suma SHAP pozostałych cech: base_value + Σ top + rest = logit (I7)
    shap_ms: float
    features: np.ndarray  # wektor cech (w trybie windows średnia ważona okien) — do inference-log


@dataclass(frozen=True)
class ModelArtifact:
    version: str
    booster: xgb.Booster
    metadata: dict
    calibration: Calibration
    thresholds: Thresholds
    ood_min_features: int
    profile_points: np.ndarray  # (38, k) wartości percentyli profilu, rosnąco
    profile_levels: np.ndarray  # (k,) poziomy tych percentyli, np. 1, 5, …, 99
    low: np.ndarray
    high: np.ndarray
    shap_method: str

    def contributions(self, X: np.ndarray) -> np.ndarray:
        """SHAP dla wierszy X: (n, 38 + 1) — wkłady cech i bias w ostatniej kolumnie. Suma wiersza = margines."""
        return self.booster.predict(xgb.DMatrix(X), pred_contribs=True, approx_contribs=self.shap_method == "approx")

    def percentile(self, i: int, value: float) -> int:
        """Percentyl wartości cechy i: interpolacja liniowa między percentylami profilu; poza p1–p99 → 0 albo 100."""
        points = self.profile_points[i]
        if value < points[0]:
            return 0
        if value > points[-1]:
            return 100
        return int(round(float(np.interp(value, points, self.profile_levels))))

    def predict(self, features: np.ndarray) -> Prediction:
        """Tryb whole: jeden wektor cech; OOD = co najmniej m cech poza p1–p99 (lista: wszystkie takie cechy)."""
        x = np.asarray(features, dtype=np.float64).reshape(1, -1)
        outside = np.flatnonzero((x[0] < self.low) | (x[0] > self.high))
        ood = tuple(OodFeature(FEATURE_NAMES[i], float(x[0, i]), float(self.low[i]), float(self.high[i])) for i in outside)
        return self._predict(x, np.ones(1), bool(len(outside) >= self.ood_min_features), ood)

    def predict_windows(self, features: np.ndarray, token_counts) -> Prediction:
        """Tryb windows (etap IV 6.2, WF-C-09, U-31): macierz cech okien, wagi = liczby tokenów okien.

        Logit dokumentu = średnia ważona marginesów okien; SHAP uśredniany tak samo, więc I7 nadal zachodzi.
        Okno spełnia regułę OOD, gdy ma co najmniej m cech poza p1–p99 bez cech długości; flaga dokumentu, gdy spełnia
        ją co najmniej połowa okien. Lista: cechy poza zakresem z tych okien, każda z najbardziej skrajną wartością.
        """
        X = np.asarray(features, dtype=np.float64)
        weights = np.asarray(token_counts, dtype=np.float64)
        if X.ndim != 2 or X.shape[0] != len(weights) or X.shape[0] == 0 or np.any(weights <= 0):
            raise ValueError("predict_windows: macierz (okna × cechy) i dodatnie wagi dla każdego okna")

        outside = ((X < self.low) | (X > self.high)) & ~LENGTH_FEATURE_MASK
        rule = outside.sum(axis=1) >= self.ood_min_features
        flag = 2 * int(rule.sum()) >= len(X)
        ood: tuple[OodFeature, ...] = ()
        if flag:
            distance = np.maximum(self.low - X, X - self.high)  # > 0 tylko poza zakresem
            chosen = []
            for i in np.flatnonzero(outside[rule].any(axis=0)):
                rows = np.flatnonzero(rule & outside[:, i])
                row = rows[np.argmax(distance[rows, i])]
                chosen.append(OodFeature(FEATURE_NAMES[i], float(X[row, i]), float(self.low[i]), float(self.high[i])))
            ood = tuple(chosen)
        return self._predict(X, weights, flag, ood)

    def _predict(self, X: np.ndarray, weights: np.ndarray, flag: bool, ood: tuple[OodFeature, ...]) -> Prediction:
        w = weights / weights.sum()
        margins = self.booster.inplace_predict(X, predict_type="margin").astype(np.float64).reshape(-1)
        margin = float(w @ margins)
        probability = self.calibration.probability(margin)

        started = time.perf_counter()
        contribs = self.contributions(X).astype(np.float64)  # jedno wywołanie dla wszystkich okien
        shap_ms = (time.perf_counter() - started) * 1000
        shap_values = w @ contribs[:, :-1]
        base_value = float(w @ contribs[:, -1])  # bias jest ten sam dla każdego wiersza
        values = w @ X
        top = np.argsort(-np.abs(shap_values), kind="stable")[:EXPLAIN_TOP_K]

        def percentile(i: int) -> int:
            # Pokazywany percentyl: średnia ważona percentyli okien (w trybie whole — percentyl jedynego wiersza).
            return int(round(float(w @ np.array([self.percentile(i, float(row[i])) for row in X]))))

        return Prediction(
            logit=margin,
            ai_probability=probability,
            category=self.thresholds.category(probability),
            out_of_distribution=flag,
            ood_features=ood,
            base_value=base_value,
            top_contributions=tuple(
                Contribution(name=FEATURE_NAMES[i], value=float(values[i]), shap=float(shap_values[i]), percentile=percentile(i))
                for i in top
            ),
            rest_shap_sum=float(np.delete(shap_values, top).sum()),
            shap_ms=shap_ms,
            features=values,
        )


def version_from_uri(uri: str) -> str:
    """`s3://bucket/models/v1/` → `v1`."""
    return uri.rstrip("/").rsplit("/", 1)[-1]


def _profile_levels(profile: dict) -> list[str]:
    """Klucze percentyli profilu (p1, p5, …, p99) posortowane według poziomu; muszą obejmować p1 i p99."""
    keys = {key for stats in profile["features"].values() for key in stats if key[:1] == "p" and key[1:].isdigit()}
    levels = sorted(keys, key=lambda key: int(key[1:]))
    if OOD_LOW not in levels or OOD_HIGH not in levels:
        raise ArtifactError(f"Profil cech musi mieć percentyle {OOD_LOW} i {OOD_HIGH}")
    return levels


def load(
    uri: str,
    *,
    model_sha256: str,
    spacy_model: str,
    spacy_model_version: str,
    workdir: Path = Path("/tmp/model"),
    s3_client=None,
    shap_method: str = "exact",
) -> ModelArtifact:
    if shap_method not in SHAP_METHODS:
        raise ArtifactError(f"Nieznana metoda SHAP: {shap_method!r} (dozwolone: {', '.join(SHAP_METHODS)})")

    directory = fetch(uri, workdir, s3_client)
    verify_artifact_sha256(directory, model_sha256)
    verify_checksums(directory)

    metadata = json.loads((directory / "metadata.json").read_text(encoding="utf-8"))
    profile = json.loads((directory / "feature_profile.json").read_text(encoding="utf-8"))
    verify_compatibility(metadata, profile, spacy_model, spacy_model_version)

    booster = xgb.Booster()
    booster.load_model(directory / "model.ubj")
    booster.set_param({"nthread": 1})  # jedno zapytanie = jeden wiersz; wątki tylko dodają narzut
    if booster.num_features() != len(FEATURE_NAMES):
        raise ArtifactError(f"Model oczekuje {booster.num_features()} cech, schemat ma {len(FEATURE_NAMES)}")

    if metadata.get("label_meaning", {"0": "human", "1": "ai"}) != {"0": "human", "1": "ai"}:
        raise ArtifactError("metadata.json: label_meaning musi być {0: human, 1: ai} — margines rośnie w stronę AI")
    calibration, thresholds, ood_min_features = read_policy(metadata)

    features = profile["features"]
    levels = _profile_levels(profile)
    try:
        points = np.array([[float(features[name][key]) for key in levels] for name in FEATURE_NAMES])
    except (KeyError, TypeError, ValueError) as exc:
        raise ArtifactError(f"Profil cech nie ma wszystkich percentyli {levels} dla każdej cechy: {exc}") from None
    if np.any(np.diff(points, axis=1) < 0):
        raise ArtifactError("Profil cech: percentyle muszą być niemalejące")

    return ModelArtifact(
        version=version_from_uri(uri),
        booster=booster,
        metadata=metadata,
        calibration=calibration,
        thresholds=thresholds,
        ood_min_features=ood_min_features,
        profile_points=points,
        profile_levels=np.array([float(key[1:]) for key in levels]),
        low=points[:, levels.index(OOD_LOW)],
        high=points[:, levels.index(OOD_HIGH)],
        shap_method=shap_method,
    )
