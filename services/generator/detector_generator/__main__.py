"""Punkt wejścia joba GENERATE: python -m detector_generator --step generate --mode measure --params-uri s3://…/manifest.json

Tryb `measure` (PO-05, #44): --params-uri wskazuje manifest modelu w lustrze (`llm/<model>/<kwantyzacja>/manifest.json`).
Tryb `run` (porcje, kontrola jakości, cache generated/) powstaje w M09.
"""

from __future__ import annotations

import argparse
import os
import sys
import tempfile
from pathlib import Path

from . import measure, selftest, weights
from .log import event
from .server import LlamaServer

UNSET = "unset"
EXIT_NOT_IMPLEMENTED = 3
EXIT_WEIGHTS_INTEGRITY = 4


def parse_args(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(prog="detector_generator")
    parser.add_argument("--step", default="generate", choices=("generate",))
    parser.add_argument("--mode", default="run", choices=("run", "measure", "self-test"))
    parser.add_argument("--params-uri", default=UNSET)
    parser.add_argument("--run-id", default=UNSET)
    parser.add_argument("--samples", type=int, default=int(os.environ.get("MEASURE_SAMPLES", "10")))
    parser.add_argument("--max-new-tokens", type=int, default=2000)
    parser.add_argument("--threads", type=int, default=os.cpu_count() or 4)
    parser.add_argument("--ctx-size", type=int, default=4096)
    parser.add_argument("--seed", type=int, default=20261205)
    sampling = parser.add_argument_group("losowanie (domyślnie measure.SAMPLING)")
    sampling.add_argument("--temperature", type=float)
    sampling.add_argument("--top-p", type=float)
    sampling.add_argument("--top-k", type=int)
    sampling.add_argument("--presence-penalty", type=float)
    return parser.parse_args(argv)


def sampling_overrides(args: argparse.Namespace) -> dict:
    values = {"temperature": args.temperature, "top_p": args.top_p, "top_k": args.top_k,
              "presence_penalty": args.presence_penalty}
    return {k: v for k, v in values.items() if v is not None}


def main(argv: list[str] | None = None, s3=None, server_factory=LlamaServer, workdir: Path | None = None) -> int:
    args = parse_args(sys.argv[1:] if argv is None else argv)
    event("generator_started", mode=args.mode, run_id=args.run_id, aws_job_id=os.environ.get("AWS_BATCH_JOB_ID"),
          attempt=os.environ.get("AWS_BATCH_JOB_ATTEMPT"))
    if args.mode == "self-test":
        if s3 is None:
            import boto3

            s3 = boto3.client("s3")
        try:
            selftest.run(s3, os.environ["ARTIFACTS_BUCKET"], args.run_id if args.run_id != UNSET else "selftest")
        except selftest.SelfTestError as exc:
            event("selftest_failed", step="generate", error=str(exc))
            return 1
        return 0
    if args.mode != "measure":
        event("generator_mode_not_implemented", mode=args.mode)
        return EXIT_NOT_IMPLEMENTED
    if args.params_uri == UNSET:
        event("generator_bad_arguments", error="tryb measure wymaga --params-uri (manifest modelu w llm/)")
        return 2
    if s3 is None:
        import boto3

        s3 = boto3.client("s3")
    run_id = args.run_id if args.run_id != UNSET else "measure"
    try:
        with tempfile.TemporaryDirectory(dir=workdir) as tmp:
            measure.run(s3, server_factory, args.params_uri, os.environ["ARTIFACTS_BUCKET"], run_id, args.samples,
                        args.max_new_tokens, args.threads, args.ctx_size, args.seed, Path(tmp),
                        sampling=sampling_overrides(args))
    except weights.WeightsIntegrityError as exc:
        event("generator_failed", error_code="WEIGHTS_INTEGRITY", error=str(exc))
        return EXIT_WEIGHTS_INTEGRITY
    return 0


if __name__ == "__main__":
    sys.exit(main())
