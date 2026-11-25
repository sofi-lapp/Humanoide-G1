"""Persistencia en SQLite. Solo conteos y metadatos (sin imágenes, audio ni mapas del domicilio)."""
from __future__ import annotations

import json
import sqlite3
from pathlib import Path
from typing import Optional

from .models import DomainState, state_from_json, to_json


# Versión del formato guardado. Si cambia la forma del estado, se sube y `load` migra las filas viejas.
SCHEMA_VERSION = 1


class Store:
    def __init__(self, path: str | Path):
        if str(path) != ":memory:":
            Path(path).parent.mkdir(parents=True, exist_ok=True)
        self._db = sqlite3.connect(str(path), check_same_thread=False)
        self._db.execute("CREATE TABLE IF NOT EXISTS kv (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        self._db.commit()

    def load(self) -> Optional[DomainState]:
        row = self._db.execute("SELECT value FROM kv WHERE key = 'state'").fetchone()
        if row is None:
            return None
        data = json.loads(row[0])
        if "schemaVersion" not in data:  # fila anterior al versionado: el estado venía sin envoltorio
            return state_from_json(data)
        return state_from_json(data["state"])

    def save(self, state: DomainState) -> None:
        self._db.execute(
            "INSERT INTO kv(key, value) VALUES('state', ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            (json.dumps({"schemaVersion": SCHEMA_VERSION, "state": to_json(state)}, ensure_ascii=False),),
        )
        self._db.commit()
