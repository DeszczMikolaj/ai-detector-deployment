"""Jedna linia JSON na zdarzenie (CloudWatch Logs). Bez treści tekstów."""

from __future__ import annotations

import json
import sys
from datetime import datetime, timezone


def event(name: str, **fields: object) -> None:
    record = {"ts": datetime.now(timezone.utc).isoformat(timespec="seconds"), "event": name, **fields}
    print(json.dumps(record, ensure_ascii=False, default=str), file=sys.stdout, flush=True)
