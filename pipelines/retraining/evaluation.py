"""Punkt pracy modelu i metryki ewaluacji (ADR-0021, ADR-0028).

Wspólna biblioteka dla artefaktu v1.1 (R04) i workerów TRAIN / EVALUATE (R06). Tylko obliczenia na tablicach
numpy, bez dostępu do plików, S3 i modelu; wynik ma nazwy pól z kontraktów `model-metadata.v1`
i `evaluation-report.v1` (contracts/pipeline/).

Konwencje:
- etykieta 1 = AI (klasa pozytywna), 0 = człowiek;
- `margin` to surowy wynik boostera (`output_margin`), `p` — prawdopodobieństwo po kalibracji;
- próg `ai_min`: AI, gdy p ≥ ai_min; próg `human_max`: człowiek, gdy p ≤ human_max.
"""

from __future__ import annotations

import math
from dataclasses import dataclass

import numpy as np
from sklearn.metrics import average_precision_score, f1_score, matthews_corrcoef, roc_auc_score

CALIBRATION_BINS = 10  # ECE z 10 przedziałów równej szerokości (ADR-0021, pkt 3)
_RATE_TOLERANCE = 1e-9  # porównanie liczby błędów z max_rate · n bez wpływu zaokrągleń


@dataclass(frozen=True)
class Policy:
    """Parametry reguł doboru (ADR-0028, pkt 6); wartości startowe z ADR-0021 i ADR-0028."""

    max_fpr: float = 0.04
    max_fnr: float = 0.05
    max_ood_flag_rate: float = 0.05

    def __post_init__(self) -> None:
        for name in ("max_fpr", "max_fnr", "max_ood_flag_rate"):
            value = getattr(self, name)
            if not 0 < value < 1:
                raise ValueError(f"{name} musi być w przedziale (0, 1), jest {value}")

    def as_dict(self) -> dict[str, float]:
        return {"max_fpr": self.max_fpr, "max_fnr": self.max_fnr, "max_ood_flag_rate": self.max_ood_flag_rate}


@dataclass(frozen=True)
class Platt:
    """Kalibracja p = 1 / (1 + exp(a · margin + b)) (ADR-0028, pkt 1)."""

    a: float
    b: float

    def apply(self, margin: np.ndarray) -> np.ndarray:
        return _logistic(-(self.a * np.asarray(margin, dtype=float) + self.b))

    def as_dict(self) -> dict:
        return {"method": "platt", "a": self.a, "b": self.b}


@dataclass(frozen=True)
class OperatingPoint:
    """Kalibracja, progi i parametr m wyznaczone na zbiorze validation."""

    calibration: Platt
    ai_min: float
    human_max: float
    ood_min_features: int
    policy: Policy
    validation_metrics: dict[str, float]

    def probabilities(self, margin: np.ndarray) -> np.ndarray:
        return self.calibration.apply(margin)


# ---------- kalibracja ----------


def _logistic(z: np.ndarray) -> np.ndarray:
    """1 / (1 + exp(−z)) bez przepełnienia dla dużych |z|."""
    z = np.asarray(z, dtype=float)
    out = np.empty_like(z)
    pos = z >= 0
    out[pos] = 1.0 / (1.0 + np.exp(-z[pos]))
    ez = np.exp(z[~pos])
    out[~pos] = ez / (1.0 + ez)
    return out


def uncalibrated(margin: np.ndarray) -> np.ndarray:
    """Prawdopodobieństwo modelu bez kalibracji: p = 1 / (1 + exp(−margin)) (U-19)."""
    return _logistic(margin)


def _platt_loss(f: np.ndarray, t: np.ndarray, a: float, b: float) -> float:
    z = a * f + b
    # −Σ [t·log p + (1 − t)·log(1 − p)] dla p = 1 / (1 + exp(z)), zapisane stabilnie numerycznie.
    return float(np.sum(np.where(z >= 0, t * z + np.log1p(np.exp(-np.abs(z))), (t - 1) * z + np.log1p(np.exp(-np.abs(z))))))


def fit_platt(margin: np.ndarray, y: np.ndarray, max_iter: int = 100) -> Platt:
    """Platt z poprawką etykiet, metoda Newtona z wyszukiwaniem kroku (Lin, Lin, Weng 2007).

    Deterministyczna: bez losowania i bez zależności od kolejności próbek.
    """
    f = np.asarray(margin, dtype=float)
    y = np.asarray(y, dtype=int)
    _check_binary(f, y)
    n_pos, n_neg = int(y.sum()), int(len(y) - y.sum())
    hi, lo = (n_pos + 1.0) / (n_pos + 2.0), 1.0 / (n_neg + 2.0)
    t = np.where(y == 1, hi, lo)
    a, b = 0.0, math.log((n_neg + 1.0) / (n_pos + 1.0))
    loss = _platt_loss(f, t, a, b)
    sigma, eps, min_step = 1e-12, 1e-5, 1e-10
    for _ in range(max_iter):
        z = a * f + b
        p = _logistic(-z)  # prawdopodobieństwo klasy 1
        q = 1.0 - p
        d2 = p * q
        h11, h22, h21 = float(np.sum(f * f * d2)) + sigma, float(np.sum(d2)) + sigma, float(np.sum(f * d2))
        d1 = t - p
        g1, g2 = float(np.sum(f * d1)), float(np.sum(d1))
        if abs(g1) < eps and abs(g2) < eps:
            break
        det = h11 * h22 - h21 * h21
        da, db = -(h22 * g1 - h21 * g2) / det, -(-h21 * g1 + h11 * g2) / det
        gd = g1 * da + g2 * db
        step = 1.0
        while step >= min_step:
            na, nb = a + step * da, b + step * db
            new_loss = _platt_loss(f, t, na, nb)
            if new_loss < loss + 1e-4 * step * gd:
                a, b, loss = na, nb, new_loss
                break
            step /= 2.0
        else:
            break  # wyszukiwanie kroku nie poprawiło straty — jesteśmy w minimum z dokładnością numeryczną
    return Platt(a=float(a), b=float(b))


# ---------- progi ----------


def _check_binary(scores: np.ndarray, y: np.ndarray) -> None:
    if scores.shape != y.shape or scores.ndim != 1:
        raise ValueError("wyniki i etykiety muszą być jednowymiarowymi tablicami tej samej długości")
    if not np.all(np.isin(y, (0, 1))):
        raise ValueError("etykiety muszą być 0 (człowiek) albo 1 (AI)")
    if y.min() == y.max():
        raise ValueError("zbiór musi zawierać obie klasy")
    if not np.all(np.isfinite(scores)):
        raise ValueError("wyniki zawierają NaN albo nieskończoność")


def _split(p: np.ndarray, y: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    p, y = np.asarray(p, dtype=float), np.asarray(y, dtype=int)
    _check_binary(p, y)
    return np.sort(p[y == 0]), np.sort(p[y == 1])


def ai_min_threshold(p: np.ndarray, y: np.ndarray, max_fpr: float) -> float:
    """Najmniejszy próg t spośród wartości p, przy którym odsetek ludzi z p ≥ t ≤ max_fpr (ADR-0021, pkt 1)."""
    human, _ = _split(p, y)
    candidates = np.unique(p)
    false_alarms = len(human) - np.searchsorted(human, candidates, side="left")  # ludzie z p ≥ t
    ok = candidates[false_alarms <= max_fpr * len(human) + _RATE_TOLERANCE]
    if not len(ok):
        raise ValueError("żaden próg nie spełnia ograniczenia FPR")  # niemożliwe: max(p) ma najmniej fałszywych alarmów
    return float(ok.min())


def human_max_threshold(p: np.ndarray, y: np.ndarray, max_fnr: float, ai_min: float) -> float:
    """Największy próg t < ai_min spośród wartości p, przy którym odsetek AI z p ≤ t ≤ max_fnr; inaczej 0 (ADR-0028, pkt 4)."""
    _, ai = _split(p, y)
    candidates = np.unique(p)
    candidates = candidates[candidates < ai_min]
    missed = np.searchsorted(ai, candidates, side="right")  # teksty AI z p ≤ t
    ok = candidates[missed <= max_fnr * len(ai) + _RATE_TOLERANCE]
    return float(ok.max()) if len(ok) else 0.0


def tpr_at_fpr(p: np.ndarray, y: np.ndarray, fpr: float) -> float:
    """Metryka główna: największy TPR wśród progów z FPR ≤ fpr (ADR-0021, pkt 3), czyli TPR przy progu ai_min dla tego fpr."""
    threshold = ai_min_threshold(p, y, fpr)
    return rates_at(p, y, threshold)["tpr"]


def rates_at(p: np.ndarray, y: np.ndarray, ai_min: float, human_max: float | None = None) -> dict[str, float]:
    """FPR i TPR przy ai_min; przy podanym human_max także FNR (AI z p ≤ human_max) i udział pasa „niejednoznaczny”."""
    human, ai = _split(p, y)
    out = {
        "fpr": float(np.mean(human >= ai_min)),
        "tpr": float(np.mean(ai >= ai_min)),
    }
    if human_max is not None:
        p_all = np.asarray(p, dtype=float)
        out["fnr_human_max"] = float(np.mean(ai <= human_max))
        out["ambiguous_share"] = float(np.mean((p_all > human_max) & (p_all < ai_min)))
    return out


def confusion_at(p: np.ndarray, y: np.ndarray, threshold: float) -> dict[str, int]:
    """Macierz pomyłek przy decyzji „AI, gdy p ≥ threshold” (raport ewaluacji, pole confusion)."""
    p, y = np.asarray(p, dtype=float), np.asarray(y, dtype=int)
    _check_binary(p, y)
    pred = p >= threshold
    return {
        "tn": int(np.sum(~pred & (y == 0))),
        "fp": int(np.sum(pred & (y == 0))),
        "fn": int(np.sum(~pred & (y == 1))),
        "tp": int(np.sum(pred & (y == 1))),
    }


# ---------- kalibracja: ECE, Brier, przedziały ----------


def calibration_bins(p: np.ndarray, y: np.ndarray, n_bins: int = CALIBRATION_BINS) -> list[dict]:
    """Przedziały równej szerokości [k/n, (k+1)/n); ostatni zawiera 1. Pusty przedział ma n = 0 i wartości null."""
    p, y = np.asarray(p, dtype=float), np.asarray(y, dtype=int)
    _check_binary(p, y)
    idx = np.minimum((p * n_bins).astype(int), n_bins - 1)
    bins = []
    for k in range(n_bins):
        mask = idx == k
        n = int(mask.sum())
        bins.append({
            "from": k / n_bins,
            "to": (k + 1) / n_bins,
            "mean_predicted": float(p[mask].mean()) if n else None,
            "observed_rate": float(y[mask].mean()) if n else None,
            "n": n,
        })
    return bins


def expected_calibration_error(p: np.ndarray, y: np.ndarray, n_bins: int = CALIBRATION_BINS) -> float:
    """ECE = Σ (n_k / N) · |średnie p − odsetek AI| po niepustych przedziałach."""
    bins = calibration_bins(p, y, n_bins)
    total = sum(b["n"] for b in bins)
    return float(sum(b["n"] / total * abs(b["mean_predicted"] - b["observed_rate"]) for b in bins if b["n"]))


def brier_score(p: np.ndarray, y: np.ndarray) -> float:
    p, y = np.asarray(p, dtype=float), np.asarray(y, dtype=int)
    _check_binary(p, y)
    return float(np.mean((p - y) ** 2))


# ---------- reguła OOD ----------


def ood_counts(features: np.ndarray, low: np.ndarray, high: np.ndarray) -> np.ndarray:
    """Liczba cech każdej próbki poza przedziałem [low, high], czyli p1–p99 profilu treningowego (WF-C-09)."""
    x = np.asarray(features, dtype=float)
    low, high = np.asarray(low, dtype=float), np.asarray(high, dtype=float)
    if x.ndim != 2 or low.shape != (x.shape[1],) or high.shape != (x.shape[1],):
        raise ValueError("macierz cech (n × k) i granice o długości k")
    if np.any(low > high):
        raise ValueError("dolna granica większa od górnej")
    return np.sum((x < low) | (x > high), axis=1)


def ood_min_features(counts: np.ndarray, n_features: int, max_flag_rate: float) -> int:
    """Najmniejsze m z 1…n_features, przy którym flaga (≥ m cech poza zakresem) zapala się dla ≤ max_flag_rate próbek."""
    counts = np.asarray(counts, dtype=int)
    if counts.ndim != 1 or not len(counts):
        raise ValueError("liczby cech poza zakresem: niepusta tablica jednowymiarowa")
    if counts.min() < 0 or counts.max() > n_features:
        raise ValueError("liczba cech poza zakresem spoza 0…n_features")
    for m in range(1, n_features + 1):
        if np.sum(counts >= m) <= max_flag_rate * len(counts) + _RATE_TOLERANCE:
            return m
    return n_features  # nieosiągalne: przy m = n_features flaga wymaga wszystkich cech poza zakresem


def ood_flag_rate(counts: np.ndarray, m: int) -> float:
    return float(np.mean(np.asarray(counts) >= m))


# ---------- całość: punkt pracy i metryki raportu ----------


def fit_operating_point(margin: np.ndarray, y: np.ndarray, counts: np.ndarray, n_features: int,
                        policy: Policy = Policy()) -> OperatingPoint:
    """Kalibracja, progi i m na zbiorze validation (ADR-0028, pkt 1–5), z metrykami do metadata.json."""
    margin, y, counts = np.asarray(margin, dtype=float), np.asarray(y, dtype=int), np.asarray(counts, dtype=int)
    if not (len(margin) == len(y) == len(counts)):
        raise ValueError("margin, y i counts muszą mieć tę samą długość")
    platt = fit_platt(margin, y)
    p = platt.apply(margin)
    ai_min = ai_min_threshold(p, y, policy.max_fpr)
    human_max = human_max_threshold(p, y, policy.max_fnr, ai_min)
    m = ood_min_features(counts, n_features, policy.max_ood_flag_rate)
    rates = rates_at(p, y, ai_min, human_max)
    metrics = {
        "roc_auc": float(roc_auc_score(y, p)),
        "fpr_at_ai_min": rates["fpr"],
        "tpr_at_ai_min": rates["tpr"],
        "fnr_at_human_max": rates["fnr_human_max"],
        "ambiguous_share": rates["ambiguous_share"],
        "ood_flag_rate": ood_flag_rate(counts, m),
        "ece": expected_calibration_error(p, y),
        "brier": brier_score(p, y),
    }
    return OperatingPoint(calibration=platt, ai_min=ai_min, human_max=human_max, ood_min_features=m,
                          policy=policy, validation_metrics=metrics)


def report_metrics(p: np.ndarray, y: np.ndarray, ai_min: float, primary_fpr: float) -> dict[str, float]:
    """Metryki zbioru testowego dla jednego modelu (ADR-0021, pkt 3); nazwy jak w evaluation-report.v1."""
    p, y = np.asarray(p, dtype=float), np.asarray(y, dtype=int)
    rates = rates_at(p, y, ai_min)
    pred = (p >= ai_min).astype(int)
    return {
        "tpr_at_fpr": tpr_at_fpr(p, y, primary_fpr),
        "roc_auc": float(roc_auc_score(y, p)),
        "pr_auc": float(average_precision_score(y, p)),
        "fpr_at_ai_min": rates["fpr"],
        "tpr_at_ai_min": rates["tpr"],
        "ece": expected_calibration_error(p, y),
        "brier": brier_score(p, y),
        "f1_macro": float(f1_score(y, pred, average="macro")),
        "mcc": float(matthews_corrcoef(y, pred)),
    }
