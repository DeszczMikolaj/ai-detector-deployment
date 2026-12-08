"""Pomiar generacji na instancji Batch (PO-05, #44): pobranie i weryfikacja wag, ładowanie modelu, N kontynuacji."""

from __future__ import annotations

import json
import os
import statistics
import time
import urllib.request
from pathlib import Path

from . import prompts, weights
from .log import event

# Domyślne: zalecenia Qwen3 dla trybu bez rozumowania. W pomiarze nadpisywane flagami CLI (porównanie modeli
# i wpływu presence_penalty na polską odmianę); docelowo z szablonu (job-params.v1, generate.template.params).
LENGTH_TOLERANCE = 0.3  # ±30 % od celu — próg do oceny, czy model trzyma zadaną długość
SAMPLING = {"temperature": 0.7, "top_p": 0.8, "top_k": 20, "min_p": 0.0, "presence_penalty": 1.5}


def instance_info() -> dict:
    info = {"instance_type": "unknown", "cpu_model": "unknown", "vcpus": os.cpu_count()}
    try:
        token_req = urllib.request.Request("http://169.254.169.254/latest/api/token", method="PUT",
                                           headers={"X-aws-ec2-metadata-token-ttl-seconds": "60"})
        with urllib.request.urlopen(token_req, timeout=2) as r:  # noqa: S310 — adres link-local
            token = r.read().decode()
        type_req = urllib.request.Request("http://169.254.169.254/latest/meta-data/instance-type",
                                          headers={"X-aws-ec2-metadata-token": token})
        with urllib.request.urlopen(type_req, timeout=2) as r:  # noqa: S310
            info["instance_type"] = r.read().decode()
    except OSError:
        pass
    try:
        for line in Path("/proc/cpuinfo").read_text().splitlines():
            if line.startswith("model name"):
                info["cpu_model"] = line.split(":", 1)[1].strip()
                break
    except OSError:
        pass
    return info


def summarize(samples: list[dict]) -> dict:
    seconds = sorted(s["seconds"] for s in samples)
    words = [s["words"] for s in samples]
    tps = [s["tokens_per_s"] for s in samples if s["tokens_per_s"]]
    return {
        "samples": len(samples),
        "seconds_mean": round(statistics.mean(seconds), 1),
        "seconds_p50": round(statistics.median(seconds), 1),
        "seconds_max": round(seconds[-1], 1),
        "completion_tokens_mean": round(statistics.mean(s["completion_tokens"] for s in samples), 1),
        "tokens_per_s_mean": round(statistics.mean(tps), 2) if tps else None,
        "thinking_leaks": sum(1 for s in samples if s["thinking_leak"]),
        "words_mean": round(statistics.mean(words), 1),
        "words_min": min(words),
        "words_max": max(words),
        "within_length_tolerance": sum(1 for s in samples if s["within_length_tolerance"]),
        "truncated": sum(1 for s in samples if s["finish_reason"] == "length"),
    }


def run(s3, server_factory, manifest_uri: str, bucket: str, run_id: str, samples: int, max_new_tokens: int,
        threads: int, ctx_size: int, seed: int, workdir: Path, sampling: dict | None = None) -> dict:
    sampling = {**SAMPLING, **(sampling or {})}
    started = time.monotonic()
    w = weights.load_manifest(s3, manifest_uri)
    model_path = workdir / "model.gguf"
    t0 = time.monotonic()
    weights.fetch(s3, w, model_path)
    download_s = time.monotonic() - t0
    event("generator_weights_verified", model=w.model, quantization=w.quantization, seconds=round(download_s, 1))

    server = server_factory(model_path, threads, ctx_size)
    load_s = server.start()
    event("generator_model_loaded", seconds=round(load_s, 1))
    results = []
    try:
        for i, prompt in enumerate(prompts.prompts(samples)):
            t = time.monotonic()
            response = server.chat({
                "messages": [{"role": "user", "content": prompt}],
                "max_tokens": max_new_tokens, "seed": seed + i,
                "chat_template_kwargs": {"enable_thinking": False}, **sampling,
            })
            seconds = time.monotonic() - t
            text = response["choices"][0]["message"].get("content") or ""
            usage = response.get("usage", {})
            timings = response.get("timings", {})
            sample = {
                "index": i,
                "prompt_tokens": usage.get("prompt_tokens"),
                "completion_tokens": usage.get("completion_tokens", 0),
                "seconds": round(seconds, 2),
                "tokens_per_s": round(timings["predicted_per_second"], 2) if "predicted_per_second" in timings else None,
                "prompt_tokens_per_s": round(timings["prompt_per_second"], 2) if "prompt_per_second" in timings else None,
                "finish_reason": response["choices"][0].get("finish_reason"),
                "thinking_leak": "<think>" in text,
                "words": len(text.split()),
                "within_length_tolerance": abs(len(text.split()) - prompts.TARGET_WORDS) <= LENGTH_TOLERANCE * prompts.TARGET_WORDS,
                "text": text,  # teksty syntetyczne z pomiaru — do oceny jakości, nie dane klientów
            }
            results.append(sample)
            event("generator_sample_done", index=i, seconds=sample["seconds"],
                  completion_tokens=sample["completion_tokens"], tokens_per_s=sample["tokens_per_s"])
    finally:
        server.stop()

    report = {
        "schema_version": "generation-measurement.v1",
        "run_id": run_id,
        "model": w.model,
        "quantization": w.quantization,
        "weights_sha256": w.sha256,
        "weights_size_bytes": w.size_bytes,
        "instance": instance_info(),
        "threads": threads,
        "ctx_size": ctx_size,
        "max_new_tokens": max_new_tokens,
        "template": prompts.TEMPLATE,
        "target_words": prompts.TARGET_WORDS,
        "sampling": sampling,
        "timings": {"weights_download_and_verify_s": round(download_s, 1), "model_load_s": round(load_s, 1),
                    "total_s": round(time.monotonic() - started, 1)},
        "summary": summarize(results),
        "samples": results,
    }
    key = f"runs/{run_id}/steps/generate/measurement.json"
    s3.put_object(Bucket=bucket, Key=key, Body=json.dumps(report, ensure_ascii=False, indent=2).encode(),
                  ContentType="application/json")
    event("generator_measurement_saved", key=key, **report["summary"])
    return report
