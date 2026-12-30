"""Niezmienniki kontraktów pipeline'u, których JSON Schema nie wyraża (contracts/pipeline/README.md).

Każda funkcja zwraca listę naruszeń (pusta = zgodnie). Producenci i konsumenci w Pythonie mogą
wywoływać je w swoich testach na prawdziwych dokumentach, tak jak check_response() dla usługi oceny.
"""

from __future__ import annotations

import hashlib
import math
from typing import Any

SPLIT_SALT = "split-v1"
VALIDATION_BUCKETS = range(0, 10)
TEST_RESERVE_BUCKETS = range(10, 15)


def split_bucket(group_key: str) -> int:
    """Wzór z ADR-0026; implementacja referencyjna jest w detector_features.text."""
    digest = hashlib.sha256(f"{SPLIT_SALT}:{group_key}".encode("utf-8")).digest()
    return int.from_bytes(digest[:8], "big") % 100


def check_job_params(doc: dict[str, Any]) -> list[str]:
    errors: list[str] = []
    step = doc["step"]
    expected = f"/runs/{doc['run_id']}/steps/{step.lower()}/"
    if doc["step_attempt"] > 1:  # ponowienie porcji: osobny prefiks, wyniki wcześniejszej próby zostają (P3)
        expected += f"attempt-{doc['step_attempt']}/"
    if not doc["output_prefix"].endswith(expected):
        errors.append(f"output_prefix musi kończyć się na {expected}")
    chunks = doc.get("chunks", [])
    if [c["chunk_index"] for c in chunks] != list(range(len(chunks))):
        errors.append("chunk_index muszą być kolejnymi liczbami od 0 (indeksy array joba)")
    seen: set[int] = set()
    for c in chunks:
        dup = seen.intersection(c["sample_ids"])
        if dup:
            errors.append(f"próbki w kilku porcjach: {sorted(dup)}")
        seen.update(c["sample_ids"])
    if step == "VALIDATE" and doc["validate"]["token_min"] > doc["validate"]["token_max"]:
        errors.append("token_min > token_max")
    if step == "GENERATE":
        template, qc = doc["generate"]["template"], doc["generate"]["qc"]
        if template["mode"] == "topic":
            missing = [p for p in ("{temat}", "{gatunek}", "{liczba_slow}") if p not in template["text"]]
            if missing:
                errors.append(f"szablon topic bez pól {missing}")
            if "{tekst}" not in template["params"]["summary_prompt"]:
                errors.append("summary_prompt bez pola {tekst}")
        if qc.get("min_length_ratio", 0) >= qc.get("max_length_ratio", math.inf):
            errors.append("min_length_ratio ≥ max_length_ratio")
    if step == "TRAIN":
        train = doc["train"]
        if not train["model_prefix"].endswith(f"/models/{train['model_version']}/"):
            errors.append("model_prefix musi kończyć się na /models/{model_version}/")
    if step == "EVALUATE":
        ev = doc["evaluate"]
        if ev["champion"] and ev["champion"]["model_version"] == ev["challenger"]["model_version"]:
            errors.append("champion i challenger to ten sam model")
        train_manifest = ev.get("train_manifest")
        if train_manifest is not None:
            uri = train_manifest["uri"]
            if "/datasets/train/" not in uri or not uri.endswith("/manifest.json"):
                errors.append("train_manifest musi wskazywać datasets/train/{snapshot}/manifest.json")
            if uri == doc["inputs"]["manifest"]["uri"]:
                errors.append("train_manifest to manifest zbioru testowego z inputs")
    return errors


def check_step_result(doc: dict[str, Any], n_features: int) -> list[str]:
    errors: list[str] = []
    counts = doc["counts"]
    if counts["total"] != counts["ok"] + counts["failed"]:
        errors.append("counts.total ≠ ok + failed")
    if doc["finished_at"] < doc["started_at"]:
        errors.append("finished_at przed started_at")
    items = doc.get("items")
    if items is not None:
        ok = sum(i["status"] == "ok" for i in items)
        if (counts["total"], counts["ok"]) != (len(items), ok):
            errors.append("counts niezgodne z items")
        ids = [i["sample_id"] for i in items]
        if len(ids) != len(set(ids)):
            errors.append("powtórzone sample_id w items")
    for i in items or []:
        if i["status"] == "ok" and "error_code" in i:
            errors.append(f"próbka {i['sample_id']}: status ok z error_code")
        feats = i.get("features")
        if feats is not None:
            if len(feats) != n_features:
                errors.append(f"próbka {i['sample_id']}: {len(feats)} cech zamiast {n_features}")
            if not all(math.isfinite(v) for v in feats):
                errors.append(f"próbka {i['sample_id']}: cechy nieskończone albo NaN")
        gen = i.get("generated")
        if gen is not None and gen["attempt"] > i["attempts"]:
            errors.append(f"próbka {i['sample_id']}: generated.attempt > attempts")
        rejected = [r["attempt"] for r in i.get("rejected_attempts", [])]
        if len(rejected) != len(set(rejected)):
            errors.append(f"próbka {i['sample_id']}: powtórzone numery prób")
    if "failure" in doc and any(k in doc for k in ("train", "evaluate")):
        errors.append("failure razem z wynikiem etapu")
    train = doc.get("train")
    if train is not None and train["files"]["model.ubj"] != train["model"]["model_sha256"]:
        errors.append("model.model_sha256 ≠ files[model.ubj]")
    if train is not None and "human_max" in train and not train["human_max"] < train["ai_min"]:
        errors.append("human_max ≥ ai_min: kategorie się nakładają (ADR-0028, pkt 4)")
    return errors


def check_dataset_manifest(doc: dict[str, Any], feature_names: list[str]) -> list[str]:
    errors: list[str] = []
    if doc["feature_names"] != feature_names:
        errors.append("feature_names różni się od FEATURE_NAMES wersji schematu cech")
    members = doc["members"]
    ids = [m["sample_id"] for m in members]
    if len(ids) != len(set(ids)):
        errors.append("powtórzone sample_id")
    counts = doc["counts"]
    if counts["total"] != len(members) or doc["features"]["rows"] != len(members):
        errors.append("counts.total i features.rows muszą równać się liczbie członków")
    for label in ("human", "ai"):
        if counts[label] != sum(m["label"] == label for m in members):
            errors.append(f"counts.{label} niezgodne z members")
    for split in ("train", "validation", "test"):
        n = sum(m["split"] == split for m in members)
        if counts["by_split"].get(split, 0) != n:
            errors.append(f"counts.by_split.{split} niezgodne z members")
    groups: dict[str, set[str]] = {}
    for m in members:
        sid = m["sample_id"]
        if m["split_bucket"] != split_bucket(m["group_key"]):
            errors.append(f"próbka {sid}: split_bucket nie wynika z group_key (ADR-0026)")
        if m["label"] == "human" and m["text_sha256"] != m["group_key"]:
            errors.append(f"próbka {sid}: kluczem grupy próbki ludzkiej jest jej text_sha256")
        groups.setdefault(m["group_key"], set()).add(m["split"])
        if doc["purpose"] == "test":
            if m["split"] != "test":
                errors.append(f"próbka {sid}: w snapshocie testowym split = test")
            continue
        b = m["split_bucket"]
        if b in TEST_RESERVE_BUCKETS:
            errors.append(f"próbka {sid}: kubełek rezerwy testowej w snapshocie treningowym (ADR-0020)")
        elif m["split"] != ("validation" if b in VALIDATION_BUCKETS else "train"):
            errors.append(f"próbka {sid}: split niezgodny z kubełkiem {b}")
    for key, splits in groups.items():
        if len(splits) > 1:
            errors.append(f"grupa {key[:12]}…: członkowie w różnych częściach {sorted(splits)}")
    return errors


def check_evaluation_report(doc: dict[str, Any]) -> list[str]:
    errors: list[str] = []
    gates = doc["gates"]
    codes = [g["code"] for g in gates]
    if len(codes) != len(set(codes)):
        errors.append("powtórzone bramki")
    if doc["promotable"] != all(g["passed"] for g in gates if g["blocking"]):
        errors.append("promotable ≠ zaliczone wszystkie bramki blokujące (ADR-0021, pkt 5)")
    if "G6" not in codes or not next(g for g in gates if g["code"] == "G6")["blocking"]:
        errors.append("G6 musi wystąpić i być blokująca")
    no_champion = doc["champion"] is None
    if no_champion:
        if {"G1", "G3"} & set(codes):
            errors.append("bez championa nie ma bramek porównawczych G1 i G3")
        if doc["calibration"]["champion"] is not None:
            errors.append("bez championa calibration.champion = null")
    for g in gates:
        if no_champion and (g["champion_value"] is not None or g["delta"] is not None):
            errors.append(f"{g['code']}: bez championa champion_value i delta = null")
        if None not in (g.get("champion_value"), g.get("challenger_value"), g.get("delta")):
            if not math.isclose(g["delta"], g["challenger_value"] - g["champion_value"], abs_tol=1e-6):
                errors.append(f"{g['code']}: delta ≠ challenger − champion")
    for m in doc["metrics"]:
        name = f"{m['name']}/{m['slice_type']}/{m['slice_value']}"
        if (m["slice_type"] == "ALL") != (m["slice_value"] is None):
            errors.append(f"{name}: slice_value = null wtedy i tylko wtedy, gdy slice_type = ALL")
        if no_champion and any(m[k] is not None for k in ("champion", "delta", "ci_low", "ci_high")):
            errors.append(f"{name}: bez championa pola porównania = null")
        if m["champion"] is not None and m["delta"] is not None:
            if not math.isclose(m["delta"], m["challenger"] - m["champion"], abs_tol=1e-6):
                errors.append(f"{name}: delta ≠ challenger − champion")
        if None not in (m["ci_low"], m["ci_high"]) and m["ci_low"] > m["ci_high"]:
            errors.append(f"{name}: ci_low > ci_high")
    primary = doc["primary_metric"]["name"]
    if not any(m["name"] == primary and m["slice_type"] == "ALL" for m in doc["metrics"]):
        errors.append("brak metryki głównej dla wycinka ALL")
    models = {doc["challenger"]["model_version"]} | ({doc["champion"]["model_version"]} if not no_champion else set())
    if {c["model_version"] for c in doc["confusion"]} != models:
        errors.append("macierze pomyłek muszą być dokładnie dla ocenianych modeli")
    ranks = sorted(i["rank_challenger"] for i in doc["importance"])
    if ranks != list(range(1, len(ranks) + 1)):
        errors.append("rank_challenger musi być permutacją 1…n")
    for model in ("challenger", "champion"):
        cal = doc["calibration"][model]
        if cal is not None and sum(b["n"] for b in cal["bins"]) > doc["test_set"]["size"]:
            errors.append(f"calibration.{model}: więcej próbek w przedziałach niż w zbiorze testowym")
    return errors


def check_sample_record(doc: dict[str, Any]) -> list[str]:
    errors: list[str] = []
    text = doc["text"]
    if hashlib.sha256(text.encode("utf-8")).hexdigest() != doc["text_sha256"]:
        errors.append("text_sha256 nie jest skrótem pola text")
    if len(text) != doc["char_count"]:
        errors.append("char_count ≠ liczba punktów kodowych tekstu")
    if doc["label"] == "human" and doc["group_key"] != doc["text_sha256"]:
        errors.append("kluczem grupy próbki ludzkiej jest jej text_sha256 (ADR-0026)")
    return errors


def check_generated_text(doc: dict[str, Any]) -> list[str]:
    errors: list[str] = []
    text = doc["text"]
    if hashlib.sha256(text.encode("utf-8")).hexdigest() != doc["text_sha256"]:
        errors.append("text_sha256 nie jest skrótem pola text")
    if len(text) != doc["char_count"]:
        errors.append("char_count ≠ liczba punktów kodowych tekstu")
    if [r["attempt"] for r in doc["rejected_attempts"]] != list(range(1, doc["attempt"])):
        errors.append("rejected_attempts muszą obejmować wszystkie próby przed przyjętą")
    return errors


def check_inference_log(doc: dict[str, Any], feature_names: list[str]) -> list[str]:
    errors: list[str] = []
    known = set(feature_names)
    feats = doc["features"]
    if feats is not None:
        if len(feats) != len(feature_names):
            errors.append(f"{len(feats)} cech zamiast {len(feature_names)}")
        if not all(math.isfinite(v) for v in feats):
            errors.append("cechy nieskończone albo NaN")
    for field in ("ood_features", "top_features"):
        unknown = [n for n in doc[field] if n not in known]
        if unknown:
            errors.append(f"{field}: nazwy spoza FEATURE_NAMES: {unknown}")
    # Limit długości działa przed tokenizacją, więc tylko TEXT_TOO_LONG nie ma liczby tokenów.
    if (doc["token_count"] is None) != (doc["error_code"] == "TEXT_TOO_LONG"):
        errors.append("token_count jest null wtedy i tylko wtedy, gdy error_code = TEXT_TOO_LONG")
    return errors


def check_model_metadata(doc: dict[str, Any], feature_names: list[str]) -> list[str]:
    errors: list[str] = []
    if doc["feature_names"] != feature_names:
        errors.append("feature_names różni się od FEATURE_NAMES wersji schematu cech")
    imp = doc["feature_importance"]
    if sorted(imp["ranking"]) != sorted(feature_names):
        errors.append("feature_importance.ranking nie jest permutacją FEATURE_NAMES")
    if set(imp["mean_abs_shap"]) != set(feature_names):
        errors.append("feature_importance.mean_abs_shap: klucze różne od FEATURE_NAMES")
    shap = [imp["mean_abs_shap"].get(n, 0.0) for n in imp["ranking"]]
    if any(a < b for a, b in zip(shap, shap[1:])):
        errors.append("feature_importance.ranking nie jest malejący według mean_abs_shap")
    th = doc["thresholds"]
    if not th["human_max"] < th["ai_min"]:
        errors.append("human_max ≥ ai_min: kategorie się nakładają (ADR-0028, pkt 4)")
    if doc["ood_min_features"] > len(feature_names):
        errors.append(f"ood_min_features > liczba cech ({len(feature_names)})")
    val = doc["validation"]
    if val["n"] != val["n_human"] + val["n_ai"]:
        errors.append("validation.n ≠ n_human + n_ai")
    met, pol = doc["validation_metrics"], doc["policy_parameters"]
    for metric, limit in (("fpr_at_ai_min", "max_fpr"), ("fnr_at_human_max", "max_fnr"),
                          ("ood_flag_rate", "max_ood_flag_rate")):
        if met[metric] > pol[limit]:
            errors.append(f"validation_metrics.{metric} > policy_parameters.{limit}")
    # Artefakt bez ponownego treningu (v1.1) nie pochodzi z uruchomienia pipeline'u i odwrotnie.
    if ("base_model" in doc) == (doc["run_id"] is not None):
        errors.append("base_model wtedy i tylko wtedy, gdy run_id = null")
    return errors
