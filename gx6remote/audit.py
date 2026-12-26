"""Hash-chained JSONL audit log. Standard library only.

Credit: GeniusX6 (Adhip Pandey). MIT licence.

Every record carries the hash of the previous record, so deleting or
editing a past line breaks the chain and is detectable with verify().
"""
from __future__ import annotations

import hashlib
import json
import os
import threading

from .protocol import now_iso

GENESIS = "0" * 64


def _record_hash(prev: str, record: dict) -> str:
    canonical = json.dumps(record, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256((prev + canonical).encode()).hexdigest()


class AuditLog:
    def __init__(self, path: str | None):
        self.path = path
        self._lock = threading.Lock()
        self._prev = GENESIS
        if path and os.path.exists(path):
            try:
                with open(path, "rb") as fh:
                    lines = [ln for ln in fh.read().splitlines() if ln.strip()]
                if lines:
                    self._prev = json.loads(lines[-1]).get("hash", GENESIS)
            except (OSError, ValueError):
                self._prev = GENESIS

    def log(self, event: str, **fields) -> dict:
        with self._lock:
            record = {"ts": now_iso(), "event": event, **fields,
                      "prev": self._prev}
            record["hash"] = _record_hash(self._prev, record)
            self._prev = record["hash"]
            if self.path:
                parent = os.path.dirname(os.path.abspath(self.path))
                os.makedirs(parent, exist_ok=True)
                with open(self.path, "a", encoding="utf-8") as fh:
                    fh.write(json.dumps(record) + "\n")
            return record


def verify(path: str) -> tuple[bool, int, str]:
    """Return (ok, record_count, message)."""
    prev, count = GENESIS, 0
    try:
        with open(path, encoding="utf-8") as fh:
            for line in fh:
                line = line.strip()
                if not line:
                    continue
                record = json.loads(line)
                stored = record.pop("hash", None)
                if record.get("prev") != prev:
                    return False, count, f"chain break at record {count + 1}"
                if _record_hash(prev, record) != stored:
                    return False, count, f"hash mismatch at record {count + 1}"
                prev, count = stored, count + 1
    except (OSError, ValueError) as exc:
        return False, count, str(exc)
    return True, count, "chain intact"
