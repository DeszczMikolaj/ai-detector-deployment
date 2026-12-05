"""Punkt wejścia joba Batch: python -m detector_worker --step validate --mode run --params-uri s3://… --run-id 42

Parametry przychodzą z parametrów Batch (`Ref::` w definicji zadania). Etapy pipeline'u powstają w kolejnych
zadaniach: VALIDATE i EXTRACT — M10, GENERATE — M09 (osobny obraz), TRAIN i EVALUATE — R. Rubaszek.
"""

from __future__ import annotations

import argparse
import os
import sys

from . import STEPS, selftest
from .log import event

UNSET = "unset"
EXIT_NOT_IMPLEMENTED = 3


def parse_args(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(prog="detector_worker")
    parser.add_argument("--step", required=True, choices=STEPS)
    parser.add_argument("--mode", default="run", choices=("run", "self-test"))
    parser.add_argument("--params-uri", default=UNSET)
    parser.add_argument("--run-id", default=UNSET)
    return parser.parse_args(argv)


def main(argv: list[str] | None = None, s3=None) -> int:
    args = parse_args(sys.argv[1:] if argv is None else argv)
    bucket = os.environ.get("ARTIFACTS_BUCKET", "")
    event("worker_started", step=args.step, mode=args.mode, run_id=args.run_id,
          aws_job_id=os.environ.get("AWS_BATCH_JOB_ID"), attempt=os.environ.get("AWS_BATCH_JOB_ATTEMPT"))

    if args.mode == "self-test":
        if args.run_id == UNSET:
            args.run_id = "selftest"
        if s3 is None:
            import boto3

            s3 = boto3.client("s3")
        try:
            result = selftest.run(s3, bucket, args.step, args.run_id)
        except selftest.SelfTestError as exc:
            event("selftest_failed", step=args.step, error=str(exc))
            return 1
        event("selftest_passed", **result)
        return 0

    if args.params_uri == UNSET or args.run_id == UNSET:
        event("worker_bad_arguments", step=args.step, error="tryb run wymaga --params-uri i --run-id")
        return 2
    event("worker_step_not_implemented", step=args.step)
    return EXIT_NOT_IMPLEMENTED


if __name__ == "__main__":
    sys.exit(main())
