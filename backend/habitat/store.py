"""Persistencia en SQLite. Solo conteos y metadatos (sin imágenes, audio ni mapas del domicilio)."""
from __future__ import annotations

import json
import sqlite3
from pathlib import Path
from typing import Optional

from .models import DomainState, state_from_json, to_json


class Store:
    def __init__(self, path: str | Path):
        if str(path) != ":memory:":
            Path(path).parent.mkdir(parents=True, exist_ok=True)
        self._db = sqlite3.connect(str(path), check_same_thread=False)
        self._db.execute("CREATE TABLE IF NOT EXISTS kv (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        self._db.commit()

    def load(self) -> Optional[DomainState]:
        row = self._db.execute("SELECT value FROM kv WHERE key = 'state'").fetchone()
        return state_from_json(json.loads(row[0])) if row else None

    def save(self, state: DomainState) -> None:
        self._db.execute(
            "INSERT INTO kv(key, value) VALUES('state', ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            (json.dumps(to_json(state), ensure_ascii=False),),
        )
        self._db.commit()
