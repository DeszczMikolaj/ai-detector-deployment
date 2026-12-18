"""Testy biblioteki punktu pracy i metryk (ADR-0021, ADR-0028) na danych syntetycznych.

Uruchomienie z katalogu pipelines/retraining:
    pip install -r requirements-dev.txt
    pytest -q
"""

from __future__ import annotations

import copy
import json
import sys
from pathlib import Path

import numpy as np
import pytest
from jsonschema import Draft202012Validator
from sklearn.metrics import roc_curve

import evaluation as ev

ROOT = Path(__file__).resolve().parents[3]
PIPELINE_CONTRACTS = ROOT / "contracts" / "pipeline"
sys.path.insert(0, str(ROOT / "contracts" / "tests"))
import pipeline_invariants as inv  # noqa: E402 — moduł niezmienników z contracts/tests

SEED = 20261215


def _load(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def _synthetic(n: int = 4000, seed: int = SEED, a: float = -1.5, b: float = 0.3) -> tuple[np.ndarray, np.ndarray]:
    """Marginesy i etykiety z prawdziwego modelu Platta: P(AI | m) = 1 / (1 + exp(a·m + b))."""
    rng = np.random.default_rng(seed)
    margin = rng.normal(0.0, 2.5, n)
    y = (rng.random(n) < 1.0 / (1.0 + np.exp(a * margin + b))).astype(int)
    return margin, y


def _brute_ai_min(p: np.ndarray, y: np.ndarray, max_fpr: float) -> float:
    human = p[y == 0]
    return min(t for t in np.unique(p) if np.sum(human >= t) <= max_fpr * len(human) + 1e-9)


def _brute_human_max(p: np.ndarray, y: np.ndarray, max_fnr: float, ai_min: float) -> float:
    ai = p[y == 1]
    ok = [t for t in np.unique(p) if t < ai_min and np.sum(ai <= t) <= max_fnr * len(ai) + 1e-9]
    return max(ok) if ok else 0.0


# ---------- kalibracja Platta ----------


def test_platt_formula_matches_contract() -> None:
    """ADR-0028, pkt 1: p = 1 / (1 + exp(a·margin + b)), wartości z fikstury wyniku TRAIN."""
    platt = ev.Platt(a=-4.21, b=2.07)
    margins = np.array([-1.0, 0.0, 0.5, 2.0])
    expected = 1.0 / (1.0 + np.exp(-4.21 * margins + 2.07))
    assert np.allclose(platt.apply(margins), expected, rtol=0, atol=1e-15)
    assert platt.as_dict() == {"method": "platt", "a": -4.21, "b": 2.07}


def test_platt_recovers_true_parameters() -> None:
    margin, y = _synthetic(n=40_000)
    platt = ev.fit_platt(margin, y)
    assert platt.a == pytest.approx(-1.5, abs=0.05)
    assert platt.b == pytest.approx(0.3, abs=0.05)


def test_platt_is_increasing_in_margin_and_bounded() -> None:
    margin, y = _synthetic()
    platt = ev.fit_platt(margin, y)
    assert platt.a < 0
    grid = np.linspace(-50, 50, 201)
    p = platt.apply(grid)
    assert np.all(np.diff(p) >= 0)
    assert np.all((p >= 0) & (p <= 1))


def test_platt_and_uncalibrated_do_not_overflow() -> None:
    extreme = np.array([-1e4, -800.0, 0.0, 800.0, 1e4])
    with np.errstate(over="raise"):
        assert np.all(np.isfinite(ev.Platt(-1.0, 0.0).apply(extreme)))
        assert np.all(np.isfinite(ev.uncalibrated(extreme)))
    assert ev.uncalibrated(np.array([0.0]))[0] == 0.5


def test_platt_does_not_depend_on_sample_order() -> None:
    margin, y = _synthetic()
    order = np.random.default_rng(1).permutation(len(y))
    first, second = ev.fit_platt(margin, y), ev.fit_platt(margin[order], y[order])
    assert first.a == pytest.approx(second.a, rel=1e-9)
    assert first.b == pytest.approx(second.b, rel=1e-9)


def test_platt_on_separable_data_stays_finite() -> None:
    """Poprawka etykiet Platta nie pozwala parametrom uciec do nieskończoności przy idealnym rozdzieleniu."""
    margin = np.array([-3.0, -2.0, -1.0, 1.0, 2.0, 3.0])
    y = np.array([0, 0, 0, 1, 1, 1])
    platt = ev.fit_platt(margin, y)
    assert np.isfinite(platt.a) and np.isfinite(platt.b) and platt.a < 0


# ---------- progi ----------


@pytest.mark.parametrize("seed", [1, 2, 3])
def test_ai_min_matches_brute_force(seed: int) -> None:
    margin, y = _synthetic(n=600, seed=seed)
    p = ev.uncalibrated(margin)
    assert ev.ai_min_threshold(p, y, 0.04) == _brute_ai_min(p, y, 0.04)


@pytest.mark.parametrize("seed", [1, 2, 3])
def test_human_max_matches_brute_force(seed: int) -> None:
    margin, y = _synthetic(n=600, seed=seed)
    p = ev.uncalibrated(margin)
    ai_min = ev.ai_min_threshold(p, y, 0.04)
    assert ev.human_max_threshold(p, y, 0.05, ai_min) == _brute_human_max(p, y, 0.05, ai_min)


def test_ai_min_allows_exactly_max_fpr_false_alarms() -> None:
    """100 ludzi i max_fpr = 0,04: dokładnie 4 fałszywe alarmy są dopuszczalne, 5 już nie."""
    human = np.arange(100) / 1000.0  # 0,000 … 0,099
    ai = np.full(50, 0.5)
    p, y = np.concatenate([human, ai]), np.concatenate([np.zeros(100, int), np.ones(50, int)])
    ai_min = ev.ai_min_threshold(p, y, 0.04)
    assert ai_min == pytest.approx(0.096)
    assert np.sum(human >= ai_min) == 4


def test_ties_at_threshold_count_as_alarms() -> None:
    """Próg jest wartością p, a decyzja to p ≥ ai_min, więc remis z progiem jest alarmem."""
    p = np.array([0.1, 0.9, 0.9, 0.9, 0.95])
    y = np.array([0, 0, 1, 1, 1])
    ai_min = ev.ai_min_threshold(p, y, 0.4)
    assert ai_min == 0.95  # 0,9 dawałoby FPR = 1/2 > 0,4
    assert ev.rates_at(p, y, ai_min)["fpr"] == 0.0


def test_human_max_is_below_ai_min_or_zero() -> None:
    p = np.array([0.1, 0.2, 0.6, 0.7])
    y = np.array([1, 0, 0, 1])
    # Najniższy wynik (0,1) ma tekst AI, więc każdy próg poniżej ai_min = 0,6 przepuszcza 50 % tekstów AI.
    ai_min = ev.ai_min_threshold(p, y, 0.5)
    assert ai_min == 0.6
    assert ev.human_max_threshold(p, y, 0.05, ai_min) == 0.0
    margin, labels = _synthetic()
    probs = ev.uncalibrated(margin)
    ai_min = ev.ai_min_threshold(probs, labels, 0.04)
    assert ev.human_max_threshold(probs, labels, 0.05, ai_min) < ai_min


@pytest.mark.parametrize("fpr", [0.01, 0.04, 0.1])
def test_tpr_at_fpr_matches_roc_curve(fpr: float) -> None:
    margin, y = _synthetic(n=3000, seed=7)
    p = ev.uncalibrated(margin)
    roc_fpr, roc_tpr, _ = roc_curve(y, p)
    assert ev.tpr_at_fpr(p, y, fpr) == pytest.approx(roc_tpr[roc_fpr <= fpr + 1e-12].max())


def test_confusion_matches_rates() -> None:
    margin, y = _synthetic()
    p = ev.uncalibrated(margin)
    t = ev.ai_min_threshold(p, y, 0.04)
    c = ev.confusion_at(p, y, t)
    assert c["tn"] + c["fp"] + c["fn"] + c["tp"] == len(y)
    rates = ev.rates_at(p, y, t)
    assert c["fp"] / (c["fp"] + c["tn"]) == pytest.approx(rates["fpr"])
    assert c["tp"] / (c["tp"] + c["fn"]) == pytest.approx(rates["tpr"])


@pytest.mark.parametrize(
    ("p", "y", "message"),
    [
        (np.array([0.1, 0.2]), np.array([0, 0]), "obie klasy"),
        (np.array([0.1, np.nan]), np.array([0, 1]), "NaN"),
        (np.array([0.1, 0.2]), np.array([0, 2]), "etykiety"),
        (np.array([0.1, 0.2, 0.3]), np.array([0, 1]), "długości"),
    ],
)
def test_invalid_input_is_rejected(p: np.ndarray, y: np.ndarray, message: str) -> None:
    with pytest.raises(ValueError, match=message):
        ev.ai_min_threshold(p, y, 0.04)


@pytest.mark.parametrize("field", ["max_fpr", "max_fnr", "max_ood_flag_rate"])
@pytest.mark.parametrize("value", [0.0, 1.0, -0.1])
def test_policy_rejects_rates_outside_open_interval(field: str, value: float) -> None:
    with pytest.raises(ValueError, match=field):
        ev.Policy(**{field: value})


# ---------- kalibracja: przedziały, ECE, Brier ----------


def test_calibration_bins_edges_and_empty_bins() -> None:
    p = np.array([0.0, 0.05, 0.1, 0.55, 1.0])
    y = np.array([0, 0, 1, 1, 1])
    bins = ev.calibration_bins(p, y)
    assert [(b["from"], b["to"]) for b in bins] == [(k / 10, (k + 1) / 10) for k in range(10)]
    assert [b["n"] for b in bins] == [2, 1, 0, 0, 0, 1, 0, 0, 0, 1]  # 1,0 trafia do ostatniego przedziału
    assert bins[2] == {"from": 0.2, "to": 0.3, "mean_predicted": None, "observed_rate": None, "n": 0}
    assert bins[0]["mean_predicted"] == pytest.approx(0.025)
    assert bins[0]["observed_rate"] == 0.0


def test_ece_hand_example() -> None:
    p = np.array([0.05, 0.05, 0.95, 0.95])
    y = np.array([0, 1, 1, 1])
    # przedział 0: |0,05 − 0,5| = 0,45 (waga 1/2); przedział 9: |0,95 − 1| = 0,05 (waga 1/2)
    assert ev.expected_calibration_error(p, y) == pytest.approx(0.25)
    assert ev.brier_score(p, y) == pytest.approx((0.05**2 + 0.95**2 + 0.05**2 + 0.05**2) / 4)


def test_platt_improves_calibration_of_miscalibrated_scores() -> None:
    margin, y = _synthetic(n=20_000, a=-0.6, b=0.0)  # surowy margines jest „za pewny siebie”
    raw = ev.uncalibrated(margin)
    calibrated = ev.fit_platt(margin, y).apply(margin)
    assert ev.expected_calibration_error(calibrated, y) < 0.02 < ev.expected_calibration_error(raw, y)


def test_calibration_block_fits_evaluation_report_schema() -> None:
    schema = _load(PIPELINE_CONTRACTS / "evaluation-report.v1.schema.json")
    block = schema["properties"]["calibration"]["properties"]["challenger"] | {"$defs": schema["$defs"]}
    margin, y = _synthetic()
    p = ev.fit_platt(margin, y).apply(margin)
    doc = {"method": "platt", "ece": ev.expected_calibration_error(p, y), "brier": ev.brier_score(p, y),
           "bins": ev.calibration_bins(p, y)}
    assert not list(Draft202012Validator(block).iter_errors(doc))


# ---------- reguła OOD ----------


def test_ood_counts_bounds_are_inclusive() -> None:
    x = np.array([[0.0, 5.0, 10.0], [-0.1, 5.0, 10.1], [1.0, 2.0, 3.0]])
    low, high = np.array([0.0, 0.0, 0.0]), np.array([10.0, 10.0, 10.0])
    assert ev.ood_counts(x, low, high).tolist() == [0, 2, 0]


def test_ood_counts_rejects_bad_shapes() -> None:
    with pytest.raises(ValueError):
        ev.ood_counts(np.zeros((2, 3)), np.zeros(2), np.ones(2))
    with pytest.raises(ValueError, match="dolna"):
        ev.ood_counts(np.zeros((2, 2)), np.ones(2), np.zeros(2))


def test_ood_min_features_hand_example() -> None:
    counts = np.array([0] * 90 + [1] * 5 + [2] * 3 + [5] * 2)  # 100 próbek
    # m = 1: 10 % flag; m = 2: 5 % — pierwsze m z odsetkiem ≤ 5 %
    assert ev.ood_min_features(counts, 38, 0.05) == 2
    assert ev.ood_flag_rate(counts, 2) == pytest.approx(0.05)
    # m = 3…5 nadal flaguje dwie próbki z 5 cechami (2 %), więc przy 1 % dopiero m = 6.
    assert ev.ood_min_features(counts, 38, 0.01) == 6


@pytest.mark.parametrize("rate", [0.01, 0.05, 0.2])
def test_ood_min_features_is_minimal(rate: float) -> None:
    counts = np.random.default_rng(3).poisson(1.0, 2000)
    m = ev.ood_min_features(counts, 38, rate)
    assert ev.ood_flag_rate(counts, m) <= rate
    assert m == 1 or ev.ood_flag_rate(counts, m - 1) > rate


def test_ood_min_features_rejects_counts_out_of_range() -> None:
    with pytest.raises(ValueError):
        ev.ood_min_features(np.array([0, 39]), 38, 0.05)


# ---------- punkt pracy i zgodność z kontraktem model-metadata.v1 ----------


def _operating_point(n: int = 6000) -> tuple[ev.OperatingPoint, np.ndarray, np.ndarray, np.ndarray]:
    margin, y = _synthetic(n=n)
    counts = np.random.default_rng(SEED).poisson(0.8, n)
    return ev.fit_operating_point(margin, y, counts, 38), margin, y, counts


def test_operating_point_satisfies_policy() -> None:
    op, margin, y, counts = _operating_point()
    p = op.probabilities(margin)
    assert op.human_max < op.ai_min
    assert ev.rates_at(p, y, op.ai_min)["fpr"] <= op.policy.max_fpr
    assert ev.rates_at(p, y, op.ai_min, op.human_max)["fnr_human_max"] <= op.policy.max_fnr
    assert ev.ood_flag_rate(counts, op.ood_min_features) <= op.policy.max_ood_flag_rate
    assert op.validation_metrics["fpr_at_ai_min"] == ev.rates_at(p, y, op.ai_min)["fpr"]


def test_operating_point_is_deterministic() -> None:
    first, *_ = _operating_point()
    second, *_ = _operating_point()
    assert first == second


def test_operating_point_rejects_length_mismatch() -> None:
    with pytest.raises(ValueError, match="długość"):
        ev.fit_operating_point(np.zeros(3), np.array([0, 1, 1]), np.zeros(2), 38)


def test_operating_point_fits_model_metadata_contract() -> None:
    """Wynik biblioteki wstawiony do fikstury v1.1 przechodzi schemat (zamknięty) i niezmienniki z contracts/."""
    op, _, y, _ = _operating_point()
    doc = _load(PIPELINE_CONTRACTS / "fixtures" / "model-metadata" / "v1.1-import.json")
    doc["thresholds"].update(human_max=op.human_max, ai_min=op.ai_min)
    doc["calibration"] = op.calibration.as_dict()
    doc["ood_min_features"] = op.ood_min_features
    doc["policy_parameters"] = op.policy.as_dict()
    doc["validation"].update(n=len(y), n_human=int(np.sum(y == 0)), n_ai=int(np.sum(y == 1)))
    doc["validation_metrics"] = op.validation_metrics
    schema = _load(PIPELINE_CONTRACTS / "model-metadata.v1.schema.json")
    strict = _close(copy.deepcopy(schema))
    assert not [e.message for e in Draft202012Validator(strict).iter_errors(doc)]
    assert not inv.check_model_metadata(doc, doc["feature_names"])


def _close(schema):
    """Jak _strict w contracts/tests: pola spoza schematu w wyniku biblioteki to błąd (literówka w nazwie metryki)."""
    if isinstance(schema, dict):
        out = {k: _close(v) for k, v in schema.items()}
        if out.get("type") == "object" and "properties" in out and "additionalProperties" not in out:
            out["additionalProperties"] = False
        return out
    if isinstance(schema, list):
        return [_close(v) for v in schema]
    return schema


def test_report_metrics_use_contract_names() -> None:
    op, margin, y, _ = _operating_point()
    metrics = ev.report_metrics(op.probabilities(margin), y, op.ai_min, primary_fpr=0.04)
    documented = {"tpr_at_fpr", "roc_auc", "pr_auc", "fpr_at_ai_min", "tpr_at_ai_min", "ece", "brier", "f1_macro", "mcc"}
    assert set(metrics) == documented  # lista z opisu pola metrics.name w evaluation-report.v1
    assert all(np.isfinite(v) for v in metrics.values())
    # Na zbiorze, na którym wyznaczono ai_min, metryka główna przy tym samym FPR to TPR przy ai_min.
    assert metrics["tpr_at_fpr"] == pytest.approx(metrics["tpr_at_ai_min"])
