"""Seguridad por defecto y robustez del servidor (hallazgos de la auditoría)."""
import asyncio
import json
import sqlite3

from fastapi.testclient import TestClient

from habitat import server
from habitat.models import InspectionEvent
from habitat.robot import SimulatedRobot
from habitat.server import Runtime, create_app
from habitat.store import SCHEMA_VERSION, Store
from tests.conftest import operator


def test_test_actions_are_off_unless_enabled(monkeypatch):
    monkeypatch.delenv("HABITAT_SIM_ENDPOINTS", raising=False)
    with TestClient(create_app(db_path=":memory:", run_loop=False)) as c:
        assert c.post("/api/actions", json={"type": "SimulateFall"}, headers=operator(c)).status_code == 403
        assert c.get("/api/state").json()["testActions"] is False  # la app esconde el panel de pruebas
    monkeypatch.setenv("HABITAT_SIM_ENDPOINTS", "1")
    with TestClient(create_app(db_path=":memory:", run_loop=False)) as c:
        assert c.post("/api/actions", json={"type": "SimulateFall"}, headers=operator(c)).status_code == 200
        assert c.get("/api/state").json()["testActions"] is True


def test_cors_is_closed_by_default_and_configurable(monkeypatch):
    monkeypatch.delenv("HABITAT_CORS_ORIGINS", raising=False)
    with TestClient(create_app(db_path=":memory:", run_loop=False)) as c:
        r = c.get("/api/health", headers={"Origin": "http://evil.example"})
        assert "access-control-allow-origin" not in r.headers
    monkeypatch.setenv("HABITAT_CORS_ORIGINS", "http://localhost:5173")
    with TestClient(create_app(db_path=":memory:", run_loop=False)) as c:
        r = c.get("/api/health", headers={"Origin": "http://localhost:5173"})
        assert r.headers["access-control-allow-origin"] == "http://localhost:5173"
        r = c.get("/api/health", headers={"Origin": "http://evil.example"})
        assert "access-control-allow-origin" not in r.headers


def test_store_writes_a_schema_version_and_reads_legacy_rows(tmp_path):
    db = tmp_path / "h.db"
    store = Store(db)
    runtime = Runtime(store, SimulatedRobot())
    raw = json.loads(sqlite3.connect(db).execute("SELECT value FROM kv WHERE key='state'").fetchone()[0])
    assert raw["schemaVersion"] == SCHEMA_VERSION and "state" in raw
    # Fila guardada antes de este cambio: el estado sin envoltorio.
    con = sqlite3.connect(db)
    con.execute("UPDATE kv SET value=? WHERE key='state'", (json.dumps(raw["state"]),))
    con.commit()
    assert Store(db).load().properties == runtime.state.properties


def test_event_history_is_capped(monkeypatch):
    monkeypatch.setattr(server, "MAX_EVENTS", 50)
    runtime = Runtime(Store(":memory:"), SimulatedRobot())
    runtime.state.events = [InspectionEvent(f"e-{i}", i, "x") for i in range(200)]
    asyncio.run(runtime.tick())
    assert len(runtime.state.events) == 50
    assert runtime.state.events[-1].id == "e-199"  # se conservan los más recientes


class FlakyRobot(SimulatedRobot):
    def __init__(self):
        self.calls = 0

    def sync(self, state):
        self.calls += 1
        if self.calls == 1:
            raise RuntimeError("falla transitoria del adaptador")


def test_background_loop_survives_an_exception(monkeypatch):
    monkeypatch.setattr(server, "TICK_S", 0.01)
    robot = FlakyRobot()
    runtime = Runtime(Store(":memory:"), robot)

    async def run_a_bit():
        task = asyncio.create_task(runtime.run())
        await asyncio.sleep(0.2)
        task.cancel()

    asyncio.run(run_a_bit())
    assert robot.calls > 3  # siguió tickeando después del error
