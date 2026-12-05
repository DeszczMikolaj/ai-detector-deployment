"""Lokalny llama-server (OpenAI-compatible) — tylko 127.0.0.1, bez dostępu z zewnątrz."""

from __future__ import annotations

import json
import subprocess
import time
import urllib.error
import urllib.request
from pathlib import Path

LLAMA_SERVER = "/app/llama-server"


class LlamaServer:
    def __init__(self, model: Path, threads: int, ctx_size: int, port: int = 8080):
        self.base = f"http://127.0.0.1:{port}"
        self.cmd = [LLAMA_SERVER, "-m", str(model), "--host", "127.0.0.1", "--port", str(port),
                    "-t", str(threads), "-c", str(ctx_size), "-np", "1", "--jinja"]
        self.process: subprocess.Popen | None = None

    def start(self, timeout_s: float = 600) -> float:
        """Startuje serwer i czeka, aż model się załaduje (GET /health = 200). Zwraca czas ładowania (s)."""
        started = time.monotonic()
        self.process = subprocess.Popen(self.cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        while time.monotonic() - started < timeout_s:
            if self.process.poll() is not None:
                raise RuntimeError(f"llama-server zakończył się kodem {self.process.returncode}")
            try:
                with urllib.request.urlopen(f"{self.base}/health", timeout=5) as r:  # noqa: S310 — localhost
                    if r.status == 200:
                        return time.monotonic() - started
            except (urllib.error.URLError, OSError):
                pass
            time.sleep(1)
        raise TimeoutError("llama-server nie załadował modelu w oczekiwanym czasie")

    def chat(self, payload: dict, timeout_s: float = 1800) -> dict:
        request = urllib.request.Request(f"{self.base}/v1/chat/completions", data=json.dumps(payload).encode(),
                                         headers={"Content-Type": "application/json"}, method="POST")
        with urllib.request.urlopen(request, timeout=timeout_s) as r:  # noqa: S310 — localhost
            return json.loads(r.read())

    def stop(self) -> None:
        if self.process and self.process.poll() is None:
            self.process.terminate()
            try:
                self.process.wait(timeout=30)
            except subprocess.TimeoutExpired:
                self.process.kill()
