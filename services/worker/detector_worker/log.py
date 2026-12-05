"""Logi workera: jedna linia JSON na zdarzenie (CloudWatch Logs). Nigdy nie logujemy treści tekstów (AGENTS.md)."""

from __future__ import annotations

import json
import sys
from datetime import UTC, datetime


def event(name: str, **fields: object) -> None:
    record = {"ts": datetime.now(UTC).isoformat(timespec="seconds"), "event": name, **fields}
    print(json.dumps(record, ensure_ascii=False, default=str), file=sys.stdout, flush=True)
