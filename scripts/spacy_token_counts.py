"""Liczby tokenów spaCy dla próbki tekstów korpusu — pomiar szacunku tokenów admin-api (R03, U-05).

Tokeny liczy `detector_features.count_tokens` (ta sama funkcja co w usłudze oceny), na tekście znormalizowanym regułą v1.
Wynik (JSON Lines: {"text", "spacy_tokens"}) czyta test `TokenEstimateMeasurement` w admin-api, który porównuje
z nim `TokenEstimator`. Plik zawiera teksty korpusu, więc zapisuj go poza repozytorium (AGENTS.md, zasada 3).

    python scripts/spacy_token_counts.py --data …/data.tsv --n 1000 --out /tmp/token-counts.jsonl
    cd services/admin-api && ./mvnw test -Dtest=TokenEstimateMeasurement -Dtoken.counts=/tmp/token-counts.jsonl
"""

from __future__ import annotations

import argparse
import json
import random
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "pipelines" / "retraining"))

from detector_features import DEFAULT_SPACY_MODEL, count_tokens, load_nlp  # noqa: E402
from detector_features.text import TextNormalizationError, normalize_text  # noqa: E402
from train import load_texts  # noqa: E402 — ten sam odczyt korpusu co w treningu


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--data", type=Path, required=True, help="data.tsv korpusu")
    parser.add_argument("--n", type=int, default=1000, help="liczba losowych tekstów")
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--spacy-model", default=DEFAULT_SPACY_MODEL)
    args = parser.parse_args(argv)

    texts = load_texts(args.data)
    rows = random.Random(args.seed).sample(range(len(texts)), min(args.n, len(texts)))
    nlp = load_nlp(args.spacy_model)
    with args.out.open("w", encoding="utf-8") as out:
        for row in rows:
            try:
                text = normalize_text(texts[row])
            except TextNormalizationError:
                continue
            tokens = count_tokens(text, nlp)
            out.write(json.dumps({"text": text, "spacy_tokens": tokens}, ensure_ascii=False) + "\n")
    print(f"Zapisano {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
