"""Artefakt modelu v1.1 i podział holdoutu v1 (R04; U-26, ADR-0020, ADR-0026, ADR-0028).

v1.1 to booster v1 bez ponownego treningu z metadanymi kontraktu usługi oceny 1.1: kalibracją Platta,
progami `human_max` / `ai_min` i parametrem `m` reguły OOD, wyznaczonymi na połowie holdoutu v1.
Druga połowa holdoutu to zbiór testowy `test-2026-11`.

Kroki:
 1. Sprawdzenie artefaktu v1 (`checksums.json`, schemat cech) i korpusu (`data_sha256`, `labels_sha256`).
 2. Odtworzenie holdoutu jak w train.py (parametry `split` z metadata.json v1: 20 %, stratyfikacja, seed 42).
 3. `text_sha256` i `split_bucket` każdej próbki holdoutu (grupa jednoelementowa, ADR-0026);
    `split_bucket < 50` → validation, reszta → test-2026-11 (ADR-0028, pkt 7).
 4. Cechy holdoutu: z `features.csv` treningu v1 (`--features`) albo liczone spaCy (wynik w cache).
 5. Na validation: Platt, `ai_min`, `human_max`, `m` (evaluation.fit_operating_point).
 6. Artefakt `models/v1.1/`: `model.ubj` bajt w bajt z v1, ten sam `feature_profile.json`, nowy
    `metadata.json` (kontrakt model-metadata.v1, sprawdzany przed zapisem) i `checksums.json`.
 7. Na test-2026-11: metryki, kalibracja, macierz pomyłek, ważność cech wg |SHAP| i wstępne bramki G2, G4.

Wynik (`--out`, układ jak klucze w S3):
    models/v1.1/{model.ubj, feature_profile.json, metadata.json, checksums.json}   → s3://…/models/v1.1/
    holdout-v1/split.csv            wiersz korpusu, text_sha256, split_bucket, etykieta, część (do importu bazy)
    holdout-v1/features.csv         cechy holdoutu w kolejności split.csv
    holdout-v1/test-2026-11-summary.json   metryki zbioru testowego (wejście raportu ewaluacji)

Uruchomienie z katalogu głównego repo (środowisko: requirements.txt):
    python pipelines/retraining/build_v1_1.py --base artifacts/model-v1 \\
        --data …/2025-smigiel/data/train/data.tsv --labels …/labels.tsv \\
        [--features artifacts/model-v1/features.csv] --out artifacts/v1.1
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import shutil
import subprocess
import sys
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

import numpy as np
import xgboost as xgb
from jsonschema import Draft202012Validator
from sklearn.model_selection import train_test_split

import evaluation as ev
from detector_features import DEFAULT_SPACY_MODEL, FEATURE_NAMES, FEATURE_SCHEMA_VERSION
from detector_features.text import TextNormalizationError, split_bucket, text_sha256

ROOT = Path(__file__).resolve().parents[2]
CONTRACTS = ROOT / "contracts" / "pipeline"
ARTIFACT_FILES = ("model.ubj", "feature_profile.json", "metadata.json")
VALIDATION_BUCKETS_BELOW = 50  # ADR-0028, pkt 7
METADATA_SCHEMA_VERSION = "1.0"
PRIMARY_FPR = 0.04  # metryka główna: TPR przy FPR = 4 % (ADR-0021, pkt 3)
G2_MAX_FPR = 0.05  # wartości startowe bramek (ADR-0021, tab. bramek)
G4_MAX_ECE = 0.05
SHAP_MAX_SAMPLES = 5000


@dataclass(frozen=True)
class BaseArtifact:
    directory: Path
    metadata: dict
    profile: dict
    model_sha256: str
    artifact_sha256: str  # SHA-256 checksums.json = MODEL_SHA256 wersji Lambdy (ADR-0023)


def fail(message: str) -> SystemExit:
    return SystemExit(f"BŁĄD: {message}")


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def write_json(path: Path, doc: dict) -> None:
    path.write_text(json.dumps(doc, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


# ---------- 1. artefakt v1 i korpus ----------


def load_base(directory: Path) -> BaseArtifact:
    checksums_path = directory / "checksums.json"
    if not checksums_path.exists():
        raise fail(f"brak {checksums_path} — pobierz cztery pliki models/v1/ z S3")
    checksums = json.loads(checksums_path.read_text(encoding="utf-8"))
    for name in ARTIFACT_FILES:
        path = directory / name
        if not path.exists():
            raise fail(f"brak {path}")
        if sha256_file(path) != checksums.get(name):
            raise fail(f"{name}: SHA-256 niezgodny z checksums.json — plik nie pochodzi z tego artefaktu")
    metadata = json.loads((directory / "metadata.json").read_text(encoding="utf-8"))
    profile = json.loads((directory / "feature_profile.json").read_text(encoding="utf-8"))
    if str(metadata.get("feature_schema_version")) != FEATURE_SCHEMA_VERSION:
        raise fail(f"artefakt ma schemat cech v{metadata.get('feature_schema_version')}, pakiet v{FEATURE_SCHEMA_VERSION}")
    if list(metadata.get("feature_names", [])) != list(FEATURE_NAMES):
        raise fail("feature_names artefaktu różni się od FEATURE_NAMES pakietu cech")
    if set(profile.get("features", {})) != set(FEATURE_NAMES):
        raise fail("feature_profile.json nie ma profilu każdej cechy")
    if metadata.get("model_format") != "xgboost-ubj":
        raise fail(f"nieobsługiwany format modelu {metadata.get('model_format')!r}")
    return BaseArtifact(directory=directory, metadata=metadata, profile=profile,
                        model_sha256=checksums["model.ubj"], artifact_sha256=sha256_file(checksums_path))


def load_corpus(base: BaseArtifact, data: Path, labels: Path) -> tuple[list[str], np.ndarray]:
    from train import load_labels, load_texts  # ten sam odczyt korpusu co przy treningu v1 (pandas tylko tutaj)

    meta = base.metadata.get("data", {})
    if meta.get("limit"):
        raise fail("artefakt v1 trenowano na części korpusu (--limit) — holdoutu nie da się odtworzyć")
    for path, key in ((data, "data_sha256"), (labels, "labels_sha256")):
        if sha256_file(path) != meta.get(key):
            raise fail(f"{path.name}: SHA-256 różny od {key} w metadata.json v1 — to nie jest korpus treningu v1")
    texts, y = load_texts(data), np.asarray(load_labels(labels), dtype=int)
    if len(texts) != len(y) or len(y) != meta.get("n_samples"):
        raise fail(f"korpus ma {len(texts)} tekstów i {len(y)} etykiet, metadata.json v1 — {meta.get('n_samples')}")
    return texts, y


# ---------- 2–3. holdout i podział na połowy ----------


def holdout_indices(y: np.ndarray, split: dict) -> tuple[np.ndarray, np.ndarray]:
    """Indeksy podziału train.py: train_test_split zależy tylko od liczby próbek, etykiet i seeda, nie od cech."""
    if not split.get("stratified", False):
        raise fail("metadata.json v1: oczekiwany podział stratyfikowany")
    train_idx, holdout_idx = train_test_split(np.arange(len(y)), test_size=split["test_size"], stratify=y,
                                              random_state=split["seed"])
    return train_idx, holdout_idx


def hash_texts(texts: list[str], rows: np.ndarray) -> list[str]:
    hashes = []
    for row in rows:
        try:
            hashes.append(text_sha256(texts[row]))
        except TextNormalizationError as e:
            raise fail(f"wiersz korpusu {row}: {e.code} — {e}") from e
    return hashes


def parts_of(hashes: list[str]) -> tuple[np.ndarray, np.ndarray]:
    buckets = np.array([split_bucket(h) for h in hashes], dtype=int)  # klucz grupy = własny hash (ADR-0026, pkt 1)
    return buckets, np.where(buckets < VALIDATION_BUCKETS_BELOW, "validation", "test")


# ---------- 4. cechy holdoutu ----------


def read_features_csv(path: Path) -> tuple[list[str], np.ndarray, np.ndarray]:
    with path.open(encoding="utf-8", newline="") as f:
        reader = csv.reader(f)
        header = next(reader)
        if header != ["text_sha256", "label", *FEATURE_NAMES]:
            raise fail(f"{path}: nieoczekiwany nagłówek")
        rows = list(reader)
    return ([r[0] for r in rows], np.array([int(r[1]) for r in rows], dtype=int),
            np.array([[float(v) for v in r[2:]] for r in rows], dtype=float).reshape(len(rows), len(FEATURE_NAMES)))


def write_features_csv(path: Path, hashes: list[str], y: np.ndarray, X: np.ndarray) -> None:
    with path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(["text_sha256", "label", *FEATURE_NAMES])
        for h, label, row in zip(hashes, y, X):
            writer.writerow([h, int(label), *(repr(float(v)) for v in row)])


def holdout_features(args: argparse.Namespace, texts: list[str], y: np.ndarray, holdout_idx: np.ndarray,
                     hashes: list[str], cache: Path) -> np.ndarray:
    if args.features:
        from train import load_features_csv

        X_all, y_cached = load_features_csv(args.features)
        if len(y_cached) != len(y) or not np.array_equal(y_cached, y):
            raise fail(f"{args.features}: etykiety albo liczba wierszy niezgodne z korpusem")
        return X_all[holdout_idx]
    if cache.exists():
        cached_hashes, cached_y, X = read_features_csv(cache)
        if cached_hashes == hashes and np.array_equal(cached_y, y[holdout_idx]):
            print(f"Używam cache cech holdoutu: {cache}")
            return X
        raise fail(f"cache {cache} nie pasuje do holdoutu — usuń go")
    from train import extract_with_progress

    print(f"Liczenie {len(FEATURE_NAMES)} cech dla {len(holdout_idx)} tekstów holdoutu (model {args.spacy_model})...")
    return extract_with_progress([texts[i] for i in holdout_idx], args.spacy_model, args.batch_size, args.n_process)


# ---------- 5–7. model, punkt pracy, metryki ----------


def margins(booster: xgb.Booster, X: np.ndarray) -> np.ndarray:
    return booster.predict(xgb.DMatrix(X), output_margin=True).astype(float)


def ood_bounds(profile: dict) -> tuple[np.ndarray, np.ndarray]:
    features = profile["features"]
    return (np.array([features[n]["p1"] for n in FEATURE_NAMES], dtype=float),
            np.array([features[n]["p99"] for n in FEATURE_NAMES], dtype=float))


def shap_importance(booster: xgb.Booster, X: np.ndarray, seed: int) -> list[dict]:
    if len(X) > SHAP_MAX_SAMPLES:
        X = X[np.random.default_rng(seed).choice(len(X), SHAP_MAX_SAMPLES, replace=False)]
    contribs = booster.predict(xgb.DMatrix(X), pred_contribs=True)[:, :-1]
    mean_abs = np.abs(contribs).mean(axis=0)
    order = np.argsort(-mean_abs, kind="stable")
    return [{"feature": FEATURE_NAMES[i], "mean_abs_shap": float(mean_abs[i]), "rank": r}
            for r, i in enumerate(order, start=1)]


def percent(rate: float) -> str:
    return f"{rate * 100:g} %".replace(".", ",")


def build_metadata(base: BaseArtifact, op: ev.OperatingPoint, y_val: np.ndarray, args: argparse.Namespace,
                   created_at: str, commit: str) -> dict:
    meta = base.metadata
    policy = (f"ai_min: najmniejszy próg z FPR ≤ {percent(op.policy.max_fpr)} na zbiorze walidacyjnym; "
              f"human_max: największy próg poniżej ai_min z FNR ≤ {percent(op.policy.max_fnr)}; "
              f"zbiór walidacyjny: połowa holdoutu {args.base_model_version} z split_bucket < {VALIDATION_BUCKETS_BELOW} "
              "(ADR-0028)")
    doc = {
        "schema_version": METADATA_SCHEMA_VERSION,
        "model_version": args.model_version,
        "run_id": None,
        "created_at": created_at,
        "git_commit": commit,
        "base_model": {"model_version": args.base_model_version, "model_sha256": base.model_sha256,
                       "artifact_sha256": base.artifact_sha256},
        "feature_schema_version": str(meta["feature_schema_version"]),
        "feature_names": list(meta["feature_names"]),
        "detector_features_version": meta["detector_features_version"],
        "spacy": meta["spacy"],
        "xgboost_version": meta["xgboost_version"],
        "python_version": meta["python_version"],
        "model_format": meta["model_format"],
        "label_meaning": meta["label_meaning"],
    }
    if "decision_threshold" in meta:
        doc["decision_threshold"] = meta["decision_threshold"]
    doc |= {
        "hyperparameters": meta["hyperparameters"],
        "split": meta["split"],
        "metrics": meta.get("metrics", {}),
        "feature_importance": meta["feature_importance"],
        "thresholds": {"human_max": op.human_max, "ai_min": op.ai_min, "policy": policy},
        "calibration": op.calibration.as_dict(),
        "ood_min_features": op.ood_min_features,
        "policy_parameters": op.policy.as_dict(),
        "validation": {
            "description": (f"holdout {args.base_model_version} ({percent(meta['split']['test_size'])}, stratyfikacja, "
                            f"seed {meta['split']['seed']}), split_bucket < {VALIDATION_BUCKETS_BELOW} (ADR-0028, pkt 7)"),
            "n": int(len(y_val)), "n_human": int(np.sum(y_val == 0)), "n_ai": int(np.sum(y_val == 1)),
        },
        "validation_metrics": op.validation_metrics,
        "data": {k: meta["data"][k] for k in ("n_samples", "data_sha256", "labels_sha256")},
    }
    return doc


def check_metadata(doc: dict) -> None:
    """Producent sprawdza swój dokument kontraktem (schemat zamknięty jak w testach) i niezmiennikami."""
    sys.path.insert(0, str(ROOT / "contracts" / "tests"))
    import pipeline_invariants as inv

    schema = json.loads((CONTRACTS / "model-metadata.v1.schema.json").read_text(encoding="utf-8"))
    errors = [f"{'/'.join(map(str, e.absolute_path)) or '<root>'}: {e.message}"
              for e in Draft202012Validator(_closed(schema)).iter_errors(doc)]
    errors += inv.check_model_metadata(doc, list(FEATURE_NAMES))
    if errors:
        raise fail("metadata.json niezgodny z kontraktem model-metadata.v1:\n  " + "\n  ".join(errors))


def _closed(schema):
    if isinstance(schema, dict):
        out = {k: _closed(v) for k, v in schema.items()}
        if out.get("type") == "object" and "properties" in out and "additionalProperties" not in out:
            out["additionalProperties"] = False
        return out
    if isinstance(schema, list):
        return [_closed(v) for v in schema]
    return schema


def summarize_test_set(args: argparse.Namespace, base: BaseArtifact, op: ev.OperatingPoint, booster: xgb.Booster,
                 X_test: np.ndarray, y_test: np.ndarray, counts_test: np.ndarray, seed: int) -> dict:
    p = op.probabilities(margins(booster, X_test))
    metrics = ev.report_metrics(p, y_test, op.ai_min, PRIMARY_FPR)
    fpr, ece = metrics["fpr_at_ai_min"], metrics["ece"]
    return {
        "test_set": {"name": args.test_set_name, "size": int(len(y_test)), "n_human": int(np.sum(y_test == 0)),
                     "n_ai": int(np.sum(y_test == 1)),
                     "rule": f"holdout {args.base_model_version}, split_bucket ≥ {VALIDATION_BUCKETS_BELOW} (ADR-0028, pkt 7)"},
        "challenger": {"model_version": args.model_version, "model_sha256": base.model_sha256},
        "primary_metric": {"name": "tpr_at_fpr", "fpr": PRIMARY_FPR},
        "metrics": metrics,
        "calibration": {"method": "platt", "ece": ece, "brier": metrics["brier"], "bins": ev.calibration_bins(p, y_test)},
        "confusion": {"model_version": args.model_version, "threshold": op.ai_min, **ev.confusion_at(p, y_test, op.ai_min)},
        "importance": shap_importance(booster, X_test, seed),
        "ood_flag_rate": ev.ood_flag_rate(counts_test, op.ood_min_features),
        "gates_preview": [
            {"code": "G2", "rule": f"FPR challengera przy ai_min ≤ {percent(G2_MAX_FPR)}", "threshold": G2_MAX_FPR,
             "challenger_value": fpr, "passed": fpr <= G2_MAX_FPR, "blocking": True},
            {"code": "G4", "rule": f"ECE challengera ≤ {str(G4_MAX_ECE).replace('.', ',')}", "threshold": G4_MAX_ECE,
             "challenger_value": ece, "passed": ece <= G4_MAX_ECE, "blocking": True},
        ],
    }


# ---------- przebieg ----------


def git_commit() -> str:
    try:
        commit = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True,
                                         stderr=subprocess.DEVNULL).strip()
        dirty = subprocess.check_output(["git", "status", "--porcelain", "--untracked-files=no"], cwd=ROOT, text=True,
                                        stderr=subprocess.DEVNULL).strip()
    except (OSError, subprocess.CalledProcessError) as e:
        raise fail("nie udało się odczytać commita repozytorium (git rev-parse HEAD)") from e
    if dirty:
        print("UWAGA: niezatwierdzone zmiany w repozytorium — git_commit w metadata.json ich nie obejmuje.")
    return commit


def parse_args(argv: list[str] | None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--base", type=Path, required=True, help="katalog artefaktu v1 (cztery pliki z models/v1/)")
    parser.add_argument("--data", type=Path, required=True, help="data.tsv korpusu treningu v1")
    parser.add_argument("--labels", type=Path, required=True, help="labels.tsv korpusu treningu v1")
    parser.add_argument("--out", type=Path, required=True, help="katalog wyjściowy (układ jak w S3)")
    parser.add_argument("--features", type=Path, help="features.csv z treningu v1 (wszystkie wiersze korpusu); "
                                                       "bez niego cechy holdoutu liczy spaCy")
    parser.add_argument("--spacy-model", default=DEFAULT_SPACY_MODEL)
    parser.add_argument("--batch-size", type=int, default=100)
    parser.add_argument("--n-process", type=int, default=1)
    parser.add_argument("--model-version", default="v1.1")
    parser.add_argument("--base-model-version", default="v1")
    parser.add_argument("--test-set-name", default="test-2026-11")
    parser.add_argument("--max-fpr", type=float, default=ev.Policy.max_fpr)
    parser.add_argument("--max-fnr", type=float, default=ev.Policy.max_fnr)
    parser.add_argument("--max-ood-flag-rate", type=float, default=ev.Policy.max_ood_flag_rate)
    parser.add_argument("--created-at", help="czas w metadata.json (RFC 3339 z Z); domyślnie teraz — "
                                             "podaj, żeby powtórzone uruchomienie dało identyczne pliki")
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    policy = ev.Policy(max_fpr=args.max_fpr, max_fnr=args.max_fnr, max_ood_flag_rate=args.max_ood_flag_rate)
    created_at = args.created_at or datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    commit = git_commit()

    base = load_base(args.base)
    texts, y = load_corpus(base, args.data, args.labels)
    seed = int(base.metadata["split"]["seed"])
    train_idx, holdout_idx = holdout_indices(y, base.metadata["split"])
    print(f"Korpus: {len(y)} próbek; holdout {len(holdout_idx)} (odtworzony podział v1, seed {seed}).")

    hashes = hash_texts(texts, holdout_idx)
    buckets, parts = parts_of(hashes)
    train_hashes = set(hash_texts(texts, train_idx))
    leaked = sum(h in train_hashes for h in hashes)
    duplicated = len(hashes) - len(set(hashes))
    if leaked or duplicated:
        print(f"UWAGA: {leaked} tekstów holdoutu występuje też w części treningowej, {duplicated} powtórzeń w holdoucie "
              "(ten sam text_sha256 trafia zawsze do tej samej połowy).")

    holdout_dir = args.out / "holdout-v1"
    holdout_dir.mkdir(parents=True, exist_ok=True)
    X = holdout_features(args, texts, y, holdout_idx, hashes, holdout_dir / "features.csv")
    y_h = y[holdout_idx]
    write_features_csv(holdout_dir / "features.csv", hashes, y_h, X)
    with (holdout_dir / "split.csv").open("w", encoding="utf-8", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(["corpus_row", "text_sha256", "split_bucket", "label", "part"])
        for row, h, b, label, part in zip(holdout_idx, hashes, buckets, y_h, parts):
            writer.writerow([int(row), h, int(b), int(label), part])

    booster = xgb.Booster(model_file=str(base.directory / "model.ubj"))
    low, high = ood_bounds(base.profile)
    val, test = parts == "validation", parts == "test"
    counts = ev.ood_counts(X, low, high)
    op = ev.fit_operating_point(margins(booster, X[val]), y_h[val], counts[val], len(FEATURE_NAMES), policy)
    print(f"Validation: {int(val.sum())} próbek; test {args.test_set_name}: {int(test.sum())} próbek.")
    print(f"  Platt a = {op.calibration.a:.4f}, b = {op.calibration.b:.4f}; ai_min = {op.ai_min:.4f}, "
          f"human_max = {op.human_max:.4f}, m = {op.ood_min_features}")

    metadata = build_metadata(base, op, y_h[val], args, created_at, commit)
    check_metadata(metadata)
    model_dir = args.out / "models" / args.model_version
    model_dir.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(base.directory / "model.ubj", model_dir / "model.ubj")
    shutil.copyfile(base.directory / "feature_profile.json", model_dir / "feature_profile.json")
    write_json(model_dir / "metadata.json", metadata)
    checksums = {name: sha256_file(model_dir / name) for name in ARTIFACT_FILES}
    if checksums["model.ubj"] != base.model_sha256:
        raise fail("model.ubj po skopiowaniu różni się od v1")
    write_json(model_dir / "checksums.json", checksums)

    summary = summarize_test_set(args, base, op, booster, X[test], y_h[test], counts[test], seed)
    summary["holdout"] = {"size": int(len(holdout_idx)), "validation": int(val.sum()), "test": int(test.sum()),
                          "leaked_from_train": int(leaked), "duplicates": int(duplicated)}
    write_json(holdout_dir / f"{args.test_set_name}-summary.json", summary)

    m = summary["metrics"]
    print(f"Test {args.test_set_name}: TPR@FPR={percent(PRIMARY_FPR)} = {m['tpr_at_fpr']:.3f}, ROC-AUC = {m['roc_auc']:.3f}, "
          f"FPR przy ai_min = {m['fpr_at_ai_min']:.3f}, ECE = {m['ece']:.3f}")
    for gate in summary["gates_preview"]:
        print(f"  {gate['code']} ({gate['rule']}): {'zaliczona' if gate['passed'] else 'NIEZALICZONA'}")
    print(f"Artefakt: {model_dir.resolve()}  (MODEL_SHA256 = {sha256_file(model_dir / 'checksums.json')})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
