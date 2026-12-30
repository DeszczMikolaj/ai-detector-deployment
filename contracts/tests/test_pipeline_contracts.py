"""Testy kontraktów pipeline'u (R01): schematy, fikstury i niezmienniki.

Uruchomienie z katalogu głównego repo:
    pip install -r contracts/requirements-test.txt
    pytest -q -c contracts/pytest.ini contracts/tests
"""

from __future__ import annotations

import copy
import json
from pathlib import Path
from typing import Any

import pytest
from jsonschema import Draft202012Validator

import pipeline_invariants as inv

ROOT = Path(__file__).resolve().parents[2]
PIPELINE = ROOT / "contracts" / "pipeline"
FIXTURES = PIPELINE / "fixtures"
SCHEMA_PY = ROOT / "packages" / "features" / "src" / "detector_features" / "schema.py"

CONTRACTS = ["job-params", "step-result", "job-event", "dataset-manifest", "evaluation-report", "sample-record",
             "inference-log", "model-metadata", "generated-text"]


def _load(path: Path) -> Any:
    return json.loads(path.read_text(encoding="utf-8"))


SCHEMAS = {name: _load(PIPELINE / f"{name}.v1.schema.json") for name in CONTRACTS}


def _feature_names() -> list[str]:
    ns: dict = {}
    exec(compile(SCHEMA_PY.read_text(encoding="utf-8"), str(SCHEMA_PY), "exec"), ns)  # noqa: S102 — plik z repo
    return list(ns["FEATURE_NAMES"])


FEATURE_NAMES = _feature_names()


def _strict(schema: Any) -> Any:
    """Kopia schematu bez dodatkowych pól w deklaracjach obiektów: literówka w fiksturze nie przejdzie.

    Schematy są otwarte (tolerant reader, zmiany addytywne w 1.x), fikstury mają jednak zawierać tylko
    pola zadeklarowane. Bloki if/then nie mają "type", więc ich nie zamykamy.
    """
    if isinstance(schema, dict):
        out = {k: _strict(v) for k, v in schema.items()}
        if out.get("type") == "object" and "properties" in out and "additionalProperties" not in out:
            out["additionalProperties"] = False
        return out
    if isinstance(schema, list):
        return [_strict(v) for v in schema]
    return schema


def _errors(name: str, instance: Any, strict: bool = False) -> list[str]:
    schema = _strict(copy.deepcopy(SCHEMAS[name])) if strict else SCHEMAS[name]
    return [f"{'/'.join(map(str, e.absolute_path)) or '<root>'}: {e.message}"
            for e in Draft202012Validator(schema).iter_errors(instance)]


def _valid(name: str) -> list[Path]:
    return sorted((FIXTURES / name).glob("*.json"))


def _invalid(name: str) -> list[Path]:
    return sorted((FIXTURES / name / "invalid").glob("*.json"))


def _cases(paths_by_contract) -> list[Any]:
    return [pytest.param(name, path, id=f"{name}/{path.name}") for name in CONTRACTS for path in paths_by_contract(name)]


INVARIANTS = {
    "job-params": inv.check_job_params,
    "step-result": lambda d: inv.check_step_result(d, len(FEATURE_NAMES)),
    "job-event": lambda d: [],
    "dataset-manifest": lambda d: inv.check_dataset_manifest(d, FEATURE_NAMES),
    "evaluation-report": inv.check_evaluation_report,
    "sample-record": inv.check_sample_record,
    "inference-log": lambda d: inv.check_inference_log(d, FEATURE_NAMES),
    "model-metadata": lambda d: inv.check_model_metadata(d, FEATURE_NAMES),
    "generated-text": inv.check_generated_text,
}


# ---------- schematy ----------


@pytest.mark.parametrize("name", CONTRACTS)
def test_schema_is_valid_draft_2020_12(name: str) -> None:
    Draft202012Validator.check_schema(SCHEMAS[name])


@pytest.mark.parametrize("name", CONTRACTS)
def test_schema_id_matches_file(name: str) -> None:
    assert SCHEMAS[name]["$id"] == f"urn:tai-detektor:contracts:pipeline:{name}:v1"


def test_shared_defs_are_identical_across_schemas() -> None:
    """Schematy są samodzielne (bez $ref między plikami), więc wspólne $defs muszą być identyczne."""
    seen: dict[str, tuple[str, Any]] = {}
    for name, schema in SCHEMAS.items():
        for key, value in schema.get("$defs", {}).items():
            if key in seen:
                assert value == seen[key][1], f"$defs/{key} różni się w {name} i {seen[key][0]}"
            else:
                seen[key] = (name, value)


@pytest.mark.parametrize("name", CONTRACTS)
def test_every_contract_has_valid_and_invalid_fixtures(name: str) -> None:
    assert _valid(name), f"brak fikstur fixtures/{name}/*.json"
    assert _invalid(name), f"brak fikstur fixtures/{name}/invalid/*.json"


# ---------- fikstury ----------


@pytest.mark.parametrize(("name", "path"), _cases(_valid))
def test_valid_fixture_passes_strict_schema(name: str, path: Path) -> None:
    errors = _errors(name, _load(path), strict=True)
    assert not errors, "\n".join(errors)


@pytest.mark.parametrize(("name", "path"), _cases(_valid))
def test_valid_fixture_satisfies_invariants(name: str, path: Path) -> None:
    errors = INVARIANTS[name](_load(path))
    assert not errors, "\n".join(errors)


@pytest.mark.parametrize(("name", "path"), _cases(_invalid))
def test_invalid_fixture_is_rejected(name: str, path: Path) -> None:
    assert _errors(name, _load(path)), f"{path.name} powinna zostać odrzucona przez schemat {name}"


def test_job_steps_cover_every_step_code() -> None:
    steps = SCHEMAS["job-params"]["$defs"]["stepCode"]["enum"]
    for name in ("job-params", "step-result"):
        covered = {_load(p)["step"] for p in _valid(name)}
        assert covered == set(steps), f"{name}: fikstury bez etapów {sorted(set(steps) - covered)}"


def test_batch_state_change_is_not_a_worker_event() -> None:
    """Kolejka job-events niesie też zdarzenia Batch; konsument rozpoznaje je po source = aws.batch."""
    event = _load(FIXTURES / "job-event" / "external" / "batch-job-state-change.json")
    assert event["source"] == "aws.batch"
    assert _errors("job-event", event)


# ---------- niezmienniki: każda reguła łapie zepsuty dokument ----------


def _fixture(name: str, file: str) -> dict:
    return _load(FIXTURES / name / file)


def test_invariant_promotable_follows_blocking_gates() -> None:
    doc = _fixture("evaluation-report", "comparison.json")
    doc["gates"][1]["passed"] = False
    assert any("promotable" in e for e in inv.check_evaluation_report(doc))


def test_invariant_no_comparison_gates_without_champion() -> None:
    doc = _fixture("evaluation-report", "import-v1.1.json")
    g1 = copy.deepcopy(_fixture("evaluation-report", "comparison.json")["gates"][0])
    doc["gates"].insert(0, g1)
    assert any("G1 i G3" in e for e in inv.check_evaluation_report(doc))


def test_invariant_metric_delta() -> None:
    doc = _fixture("evaluation-report", "comparison.json")
    doc["metrics"][0]["delta"] = 0.5
    assert any("delta" in e for e in inv.check_evaluation_report(doc))


def test_invariant_split_bucket_follows_group_key() -> None:
    doc = _fixture("dataset-manifest", "train.json")
    doc["members"][0]["split_bucket"] = (doc["members"][0]["split_bucket"] + 1) % 100
    assert any("ADR-0026" in e for e in inv.check_dataset_manifest(doc, FEATURE_NAMES))


def test_invariant_feature_names_match_package() -> None:
    doc = _fixture("dataset-manifest", "train.json")
    doc["feature_names"] = list(reversed(doc["feature_names"]))
    assert any("FEATURE_NAMES" in e for e in inv.check_dataset_manifest(doc, FEATURE_NAMES))


def test_invariant_test_reserve_never_in_train_snapshot() -> None:
    doc = _fixture("dataset-manifest", "train.json")
    member = doc["members"][0]
    for i in range(100_000):
        key = f"{i:064x}"
        if inv.split_bucket(key) in inv.TEST_RESERVE_BUCKETS:
            member.update(group_key=key, text_sha256=key, split_bucket=inv.split_bucket(key))
            break
    assert any("rezerwy testowej" in e for e in inv.check_dataset_manifest(doc, FEATURE_NAMES))


def test_invariant_feature_vector_length() -> None:
    doc = _fixture("step-result", "extract.json")
    doc["items"][0]["features"] = doc["items"][0]["features"][:-1]
    assert any("cech zamiast" in e for e in inv.check_step_result(doc, len(FEATURE_NAMES)))


def test_invariant_step_result_counts() -> None:
    doc = _fixture("step-result", "generate.json")
    doc["counts"]["ok"] += 1
    assert inv.check_step_result(doc, len(FEATURE_NAMES))


def test_invariant_chunks_do_not_overlap() -> None:
    doc = _fixture("job-params", "generate.json")
    doc["chunks"][1]["sample_ids"].append(doc["chunks"][0]["sample_ids"][0])
    assert any("kilku porcjach" in e for e in inv.check_job_params(doc))


def test_invariant_output_prefix() -> None:
    doc = _fixture("job-params", "train.json")
    doc["output_prefix"] = doc["output_prefix"].replace("/steps/train/", "/steps/evaluate/")
    assert any("output_prefix" in e for e in inv.check_job_params(doc))


def test_invariant_output_prefix_of_chunk_retry() -> None:
    retry = _fixture("job-params", "generate-retry.json")
    assert not inv.check_job_params(retry)
    same_prefix = copy.deepcopy(retry)
    same_prefix["output_prefix"] = same_prefix["output_prefix"].replace("attempt-2/", "")
    assert any("output_prefix" in e for e in inv.check_job_params(same_prefix))
    first = _fixture("job-params", "generate.json")
    first["output_prefix"] += "attempt-1/"
    assert any("output_prefix" in e for e in inv.check_job_params(first))


@pytest.mark.parametrize(
    ("uri", "expected"),
    [
        pytest.param("s3://ai-text-detector-artifacts-example/datasets/test/test-2026-11/manifest.json",
                     "datasets/train/", id="test-set-manifest"),
        pytest.param("s3://ai-text-detector-artifacts-example/datasets/train/train-run-42/features.csv",
                     "datasets/train/", id="not-a-manifest"),
    ],
)
def test_invariant_evaluate_train_manifest(uri: str, expected: str) -> None:
    doc = _fixture("job-params", "evaluate.json")
    doc["evaluate"]["train_manifest"]["uri"] = uri
    assert any(expected in e for e in inv.check_job_params(doc))


def test_evaluate_without_train_manifest_is_valid_1_0() -> None:
    """Pole jest addytywne (1.2): parametry EVALUATE w wersji 1.0 bez niego nadal przechodzą schemat."""
    doc = _fixture("job-params", "evaluate.json")
    doc["schema_version"] = "1.0"
    del doc["evaluate"]["train_manifest"]
    assert not list(Draft202012Validator(SCHEMAS["job-params"]).iter_errors(doc))
    assert not inv.check_job_params(doc)


def test_train_manifest_is_the_challengers_snapshot() -> None:
    """Ten sam snapshot w parametrach TRAIN, w metadata.json challengera, w parametrach EVALUATE i w raporcie."""
    sha = _fixture("job-params", "train.json")["inputs"]["manifest"]["sha256"]
    assert _fixture("job-params", "evaluate.json")["evaluate"]["train_manifest"]["sha256"] == sha
    assert _fixture("model-metadata", "pipeline-train.json")["data"]["manifest_sha256"] == sha
    assert _fixture("evaluation-report", "comparison.json")["dataset"]["train_manifest_sha256"] == sha


def test_invariant_topic_template_placeholders_and_length_range() -> None:
    doc = _fixture("job-params", "generate.json")
    generate = doc["generate"]
    generate["template"]["text"] = generate["template"]["text"].replace("{gatunek}", "opowiadanie")
    generate["template"]["params"]["summary_prompt"] = "Podaj temat i gatunek."
    generate["qc"]["min_length_ratio"] = generate["qc"]["max_length_ratio"]
    errors = inv.check_job_params(doc)
    assert [any(part in e for e in errors) for part in ("{gatunek}", "{tekst}", "min_length_ratio")] == [True] * 3


def test_generate_without_1_3_fields_is_still_valid() -> None:
    """Tryb topic i zakres długości są addytywne (1.3): starsze parametry GENERATE nadal przechodzą schemat."""
    doc = _fixture("job-params", "generate.json")
    doc["schema_version"] = "1.0"
    doc["generate"]["template"].update(mode="continuation", text="Kontynuuj: {tekst_poczatku}", params={})
    del doc["generate"]["qc"]["min_length_ratio"], doc["generate"]["qc"]["max_length_ratio"]
    assert not _errors("job-params", doc)
    assert not inv.check_job_params(doc)


def test_invariant_generated_text_hash_and_attempts() -> None:
    doc = _fixture("generated-text", "topic.json")
    doc["text"] += " "
    doc["rejected_attempts"] = []
    errors = inv.check_generated_text(doc)
    assert any("text_sha256" in e for e in errors) and any("rejected_attempts" in e for e in errors)


def test_invariant_sample_record_hash() -> None:
    doc = _fixture("sample-record", "human.json")
    doc["text"] += " "
    assert any("text_sha256" in e for e in inv.check_sample_record(doc))


def test_invariant_inference_log_feature_vector() -> None:
    doc = _fixture("inference-log", "evaluated-whole.json")
    doc["features"] = doc["features"][:-1]
    assert any("cech zamiast" in e for e in inv.check_inference_log(doc, FEATURE_NAMES))


def test_invariant_inference_log_rejects_nan() -> None:
    doc = _fixture("inference-log", "evaluated-whole.json")
    doc["features"][0] = float("nan")  # json w Pythonie przepuszcza NaN, a schemat go nie odrzuci
    assert _errors("inference-log", doc) == []
    assert any("NaN" in e for e in inv.check_inference_log(doc, FEATURE_NAMES))


def test_invariant_inference_log_feature_names() -> None:
    doc = _fixture("inference-log", "evaluated-windows-ood.json")
    doc["ood_features"].append("Not_A_Feature")
    assert any("ood_features" in e for e in inv.check_inference_log(doc, FEATURE_NAMES))


def test_invariant_inference_log_token_count_only_missing_when_too_long() -> None:
    doc = _fixture("inference-log", "rejected-text-not-polish.json")
    doc["token_count"] = None
    assert _errors("inference-log", doc) == []
    assert any("token_count" in e for e in inv.check_inference_log(doc, FEATURE_NAMES))


def test_inference_log_codes_are_api_error_codes() -> None:
    """Kody odrzucenia w fiksturach pochodzą z kontraktu usługi oceny 1.1 (problem.v1, P02)."""
    codes = {_load(p)["error_code"] for p in _valid("inference-log")} - {None}
    assert codes == {"TEXT_TOO_LONG", "TEXT_TOO_SHORT", "TEXT_NOT_POLISH"}


def test_invariant_train_thresholds_do_not_overlap() -> None:
    doc = _fixture("step-result", "train.json")
    doc["train"]["human_max"] = doc["train"]["ai_min"]
    assert any("human_max" in e for e in inv.check_step_result(doc, len(FEATURE_NAMES)))


@pytest.mark.parametrize(
    ("change", "expected"),
    [
        pytest.param(lambda d: d["thresholds"].update(human_max=d["thresholds"]["ai_min"]), "human_max", id="thresholds"),
        pytest.param(lambda d: d.update(feature_names=d["feature_names"][::-1]), "FEATURE_NAMES", id="feature-names"),
        pytest.param(lambda d: d["feature_importance"]["ranking"].pop(), "permutacją", id="ranking-incomplete"),
        pytest.param(lambda d: d["feature_importance"]["ranking"].reverse(), "malejący", id="ranking-order"),
        pytest.param(lambda d: d["feature_importance"]["mean_abs_shap"].pop("Token_Count"), "mean_abs_shap", id="shap-keys"),
        pytest.param(lambda d: d.update(ood_min_features=len(FEATURE_NAMES) + 1), "ood_min_features", id="ood-m"),
        pytest.param(lambda d: d["validation"].update(n=d["validation"]["n"] + 1), "validation.n", id="validation-n"),
        pytest.param(lambda d: d["validation_metrics"].update(fpr_at_ai_min=0.05), "max_fpr", id="fpr-over-limit"),
        pytest.param(lambda d: d["validation_metrics"].update(fnr_at_human_max=0.06), "max_fnr", id="fnr-over-limit"),
        pytest.param(lambda d: d["validation_metrics"].update(ood_flag_rate=0.2), "max_ood_flag_rate", id="ood-over-limit"),
        pytest.param(lambda d: d.update(run_id=7), "base_model", id="base-model-with-run"),
    ],
)
def test_invariant_model_metadata(change, expected: str) -> None:
    doc = _fixture("model-metadata", "v1.1-import.json")
    change(doc)
    assert any(expected in e for e in inv.check_model_metadata(doc, FEATURE_NAMES))


def test_model_metadata_matches_train_result() -> None:
    """metadata.json artefaktu i wynik etapu TRAIN niosą te same progi, kalibrację i m."""
    meta = _fixture("model-metadata", "pipeline-train.json")
    train = _fixture("step-result", "train.json")["train"]
    assert meta["model_version"] == train["model"]["model_version"]
    assert meta["thresholds"]["ai_min"] == train["ai_min"]
    assert meta["thresholds"]["human_max"] == train["human_max"]
    assert meta["calibration"] == train["calibration"]
    assert meta["ood_min_features"] == train["ood_min_features"]
    assert meta["data"]["manifest_sha256"] == train["data"]["manifest_sha256"]


def test_model_metadata_thresholds_fit_inference_contract() -> None:
    """Usługa oceny przepisuje progi i kalibrację do model w odpowiedzi evaluate-response.v1 (C1)."""
    response = _load(ROOT / "contracts" / "inference" / "evaluate-response.v1.schema.json")
    model = response["$defs"]["Model"]["properties"]
    meta = _fixture("model-metadata", "v1.1-import.json")
    assert set(model["thresholds"]["required"]) <= set(meta["thresholds"])
    assert meta["calibration"]["method"] in model["calibration"]["properties"]["method"]["enum"]
