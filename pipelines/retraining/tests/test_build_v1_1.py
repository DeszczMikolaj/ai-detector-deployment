"""Testy skryptu artefaktu v1.1 (R04) na małym artefakcie v1 zbudowanym jak w train.py.

Bez spaCy: cechy przychodzą z features.csv treningu (--features) albo z cache holdoutu.
"""

from __future__ import annotations

import csv
import json
import platform
import shutil
from pathlib import Path

import numpy as np
import pytest
import xgboost as xgb
from sklearn.model_selection import train_test_split

import build_v1_1 as build
import train
from detector_features import FEATURE_NAMES, FEATURE_SCHEMA_VERSION
from detector_features.text import split_bucket, text_sha256

N = 400
CREATED_AT = "2026-12-16T09:00:00Z"
WORDS = ["dom", "las", "rzeka", "miasto", "książka", "okno", "droga", "chmura", "szkoła", "ogród"]


def _write_tsv(path: Path, header: list[str], rows: list[list]) -> None:
    path.write_text("\n".join("\t".join(map(str, r)) for r in [header, *rows]) + "\n", encoding="utf-8")


@pytest.fixture(scope="module")
def v1(tmp_path_factory: pytest.TempPathFactory) -> dict[str, Path]:
    """Korpus, features.csv i artefakt v1 zapisane tak, jak robi to train.py."""
    root = tmp_path_factory.mktemp("v1")
    rng = np.random.default_rng(42)
    y = (rng.random(N) < 0.5).astype(int)
    X = rng.normal(0.0, 1.0, (N, len(FEATURE_NAMES)))
    X[:, :3] += 1.2 * y[:, None]  # sygnał w trzech pierwszych cechach
    texts = [f"Tekst numer {i}: " + " ".join(rng.choice(WORDS, 12)) + "." for i in range(N)]
    data, labels = root / "data.tsv", root / "labels.tsv"
    _write_tsv(data, ["id", "text"], [[i, t] for i, t in enumerate(texts)])
    _write_tsv(labels, ["id", "label"], [[i, int(v)] for i, v in enumerate(y)])
    features = root / "features.csv"
    train.save_features_csv(features, X, y)

    X_train, X_test, y_train, _ = train_test_split(X, y, test_size=0.2, stratify=y, random_state=42)
    params = {"n_estimators": 30, "max_depth": 3, "learning_rate": 0.2, "random_state": 42, "n_jobs": 1}
    model = xgb.XGBClassifier(**params).fit(X_train, y_train)
    base = root / "model-v1"
    base.mkdir()
    model.save_model(base / "model.ubj")
    (base / "feature_profile.json").write_text(json.dumps(train.feature_profile(X_train)), encoding="utf-8")
    metadata = {
        "created_at": "2026-11-02T10:00:00+00:00",
        "git_commit": "0" * 40,
        "feature_schema_version": FEATURE_SCHEMA_VERSION,
        "feature_names": list(FEATURE_NAMES),
        "detector_features_version": "0.1.0",
        "spacy": {"version": "3.8.13", "model": "pl_core_news_md", "model_version": "3.8.0"},
        "xgboost_version": xgb.__version__,
        "python_version": platform.python_version(),
        "model_format": "xgboost-ubj",
        "decision_threshold": 0.5,
        "label_meaning": {"0": "human", "1": "ai"},
        "hyperparameters": params,
        "split": {"test_size": 0.2, "seed": 42, "stratified": True},
        "metrics": {"holdout": {"roc_auc": 0.9, "n": 80}},
        "feature_importance": train.shap_importance(model, X_test, 42),
        "data": {"n_samples": N, "data_sha256": train.sha256_file(data), "labels_sha256": train.sha256_file(labels),
                 "limit": None},
    }
    (base / "metadata.json").write_text(json.dumps(metadata, ensure_ascii=False), encoding="utf-8")
    checksums = {n: train.sha256_file(base / n) for n in ("model.ubj", "feature_profile.json", "metadata.json")}
    (base / "checksums.json").write_text(json.dumps(checksums), encoding="utf-8")
    return {"root": root, "data": data, "labels": labels, "features": features, "base": base}


def _run(v1: dict[str, Path], out: Path, *extra: str, base: Path | None = None) -> int:
    args = ["--base", str(base or v1["base"]), "--data", str(v1["data"]), "--labels", str(v1["labels"]),
            "--out", str(out), "--created-at", CREATED_AT, *extra]
    return build.main(args)


@pytest.fixture(scope="module")
def built(v1: dict[str, Path], tmp_path_factory: pytest.TempPathFactory) -> Path:
    out = tmp_path_factory.mktemp("out")
    assert _run(v1, out, "--features", str(v1["features"])) == 0
    return out


def _read_csv(path: Path) -> list[dict]:
    with path.open(encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def _copy_base(v1: dict[str, Path], tmp_path: Path) -> Path:
    base = tmp_path / "model-v1"
    shutil.copytree(v1["base"], base)
    return base


def _rewrite_metadata(base: Path, change) -> None:
    meta = json.loads((base / "metadata.json").read_text(encoding="utf-8"))
    change(meta)
    (base / "metadata.json").write_text(json.dumps(meta), encoding="utf-8")
    checksums = json.loads((base / "checksums.json").read_text(encoding="utf-8"))
    checksums["metadata.json"] = train.sha256_file(base / "metadata.json")
    (base / "checksums.json").write_text(json.dumps(checksums), encoding="utf-8")


# ---------- artefakt ----------


def test_artifact_keeps_v1_booster_and_profile(v1: dict[str, Path], built: Path) -> None:
    model_dir = built / "models" / "v1.1"
    assert sorted(p.name for p in model_dir.iterdir()) == ["checksums.json", "feature_profile.json", "metadata.json",
                                                           "model.ubj"]
    for name in ("model.ubj", "feature_profile.json"):
        assert (model_dir / name).read_bytes() == (v1["base"] / name).read_bytes()
    checksums = json.loads((model_dir / "checksums.json").read_text(encoding="utf-8"))
    assert checksums == {n: train.sha256_file(model_dir / n) for n in ("model.ubj", "feature_profile.json", "metadata.json")}


def test_metadata_records_base_and_operating_point(v1: dict[str, Path], built: Path) -> None:
    meta = json.loads((built / "models" / "v1.1" / "metadata.json").read_text(encoding="utf-8"))
    build.check_metadata(meta)  # schemat zamknięty i niezmienniki kontraktu model-metadata.v1
    assert meta["model_version"] == "v1.1" and meta["run_id"] is None and meta["created_at"] == CREATED_AT
    assert meta["base_model"] == {"model_version": "v1",
                                  "model_sha256": train.sha256_file(v1["base"] / "model.ubj"),
                                  "artifact_sha256": train.sha256_file(v1["base"] / "checksums.json")}
    assert meta["calibration"]["method"] == "platt"
    assert 0 <= meta["thresholds"]["human_max"] < meta["thresholds"]["ai_min"] <= 1
    assert "split_bucket < 50" in meta["validation"]["description"]
    assert "limit" not in meta["data"]


# ---------- holdout ----------


def test_holdout_is_the_train_py_split(v1: dict[str, Path], built: Path) -> None:
    """Holdout odtworzony indeksami ma dokładnie wiersze X_test z train_test_split w train.py."""
    X, y = train.load_features_csv(v1["features"])
    _, X_test, _, y_test = train_test_split(X, y, test_size=0.2, stratify=y, random_state=42)
    rows = _read_csv(built / "holdout-v1" / "features.csv")
    assert len(rows) == len(X_test) == 80
    assert np.array_equal(np.array([[float(r[n]) for n in FEATURE_NAMES] for r in rows]), X_test)
    assert [int(r["label"]) for r in rows] == y_test.tolist()


def test_parts_follow_split_bucket(v1: dict[str, Path], built: Path) -> None:
    texts = train.load_texts(v1["data"])
    split = _read_csv(built / "holdout-v1" / "split.csv")
    features = _read_csv(built / "holdout-v1" / "features.csv")
    assert [r["text_sha256"] for r in split] == [r["text_sha256"] for r in features]
    for r in split:
        assert r["text_sha256"] == text_sha256(texts[int(r["corpus_row"])])
        assert int(r["split_bucket"]) == split_bucket(r["text_sha256"])
        assert r["part"] == ("validation" if int(r["split_bucket"]) < 50 else "test")
    assert {r["part"] for r in split} == {"validation", "test"}


def test_summary_covers_test_half(built: Path) -> None:
    split = _read_csv(built / "holdout-v1" / "split.csv")
    summary = json.loads((built / "holdout-v1" / "test-2026-11-summary.json").read_text(encoding="utf-8"))
    n_test = sum(r["part"] == "test" for r in split)
    assert summary["test_set"]["size"] == n_test
    assert summary["holdout"] == {"size": len(split), "validation": len(split) - n_test, "test": n_test,
                                  "leaked_from_train": 0, "duplicates": 0}
    c = summary["confusion"]
    assert c["tn"] + c["fp"] + c["fn"] + c["tp"] == n_test
    assert sum(b["n"] for b in summary["calibration"]["bins"]) == n_test
    assert sorted(i["rank"] for i in summary["importance"]) == list(range(1, len(FEATURE_NAMES) + 1))
    assert [g["code"] for g in summary["gates_preview"]] == ["G2", "G4"]


# ---------- powtarzalność i cache ----------


def test_rerun_gives_identical_files(v1: dict[str, Path], built: Path, tmp_path: Path) -> None:
    assert _run(v1, tmp_path, "--features", str(v1["features"])) == 0
    for rel in ("models/v1.1/metadata.json", "models/v1.1/checksums.json", "holdout-v1/split.csv",
                "holdout-v1/features.csv", "holdout-v1/test-2026-11-summary.json"):
        assert (tmp_path / rel).read_bytes() == (built / rel).read_bytes(), rel


def test_holdout_feature_cache_is_reused_without_spacy(v1: dict[str, Path], built: Path, tmp_path: Path) -> None:
    (tmp_path / "holdout-v1").mkdir()
    shutil.copyfile(built / "holdout-v1" / "features.csv", tmp_path / "holdout-v1" / "features.csv")
    assert _run(v1, tmp_path) == 0  # bez --features: cechy z cache, spaCy niepotrzebny
    assert (tmp_path / "models/v1.1/metadata.json").read_bytes() == (built / "models/v1.1/metadata.json").read_bytes()


def test_stale_cache_is_rejected(v1: dict[str, Path], built: Path, tmp_path: Path) -> None:
    (tmp_path / "holdout-v1").mkdir()
    rows = (built / "holdout-v1" / "features.csv").read_text(encoding="utf-8").splitlines()
    (tmp_path / "holdout-v1" / "features.csv").write_text("\n".join([rows[0], *rows[2:]]) + "\n", encoding="utf-8")
    with pytest.raises(SystemExit, match="cache"):
        _run(v1, tmp_path)


# ---------- kontrola wejścia ----------


def test_tampered_model_is_rejected(v1: dict[str, Path], tmp_path: Path) -> None:
    base = _copy_base(v1, tmp_path)
    (base / "model.ubj").write_bytes((base / "model.ubj").read_bytes() + b"\0")
    with pytest.raises(SystemExit, match="checksums.json"):
        _run(v1, tmp_path / "out", "--features", str(v1["features"]), base=base)


def test_other_corpus_is_rejected(v1: dict[str, Path], tmp_path: Path) -> None:
    data = tmp_path / "data.tsv"
    data.write_text(v1["data"].read_text(encoding="utf-8") + "999\tDodatkowy tekst.\n", encoding="utf-8")
    args = ["--base", str(v1["base"]), "--data", str(data), "--labels", str(v1["labels"]), "--out", str(tmp_path / "o")]
    with pytest.raises(SystemExit, match="data_sha256"):
        build.main(args)


def test_partial_training_is_rejected(v1: dict[str, Path], tmp_path: Path) -> None:
    base = _copy_base(v1, tmp_path)
    _rewrite_metadata(base, lambda m: m["data"].update(limit=200))
    with pytest.raises(SystemExit, match="--limit"):
        _run(v1, tmp_path / "out", "--features", str(v1["features"]), base=base)


def test_other_feature_schema_is_rejected(v1: dict[str, Path], tmp_path: Path) -> None:
    base = _copy_base(v1, tmp_path)
    _rewrite_metadata(base, lambda m: m.update(feature_names=list(reversed(m["feature_names"]))))
    with pytest.raises(SystemExit, match="FEATURE_NAMES"):
        _run(v1, tmp_path / "out", "--features", str(v1["features"]), base=base)


def test_features_from_other_corpus_are_rejected(v1: dict[str, Path], tmp_path: Path) -> None:
    X, y = train.load_features_csv(v1["features"])
    other = tmp_path / "features.csv"
    train.save_features_csv(other, X, 1 - y)
    with pytest.raises(SystemExit, match="etykiety"):
        _run(v1, tmp_path / "out", "--features", str(other))
