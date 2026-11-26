"""Seguridad por defecto y robustez del servidor (hallazgos de la auditoría)."""
import asyncio
import json
import sqlite3

import pytest

from fastapi.testclient import TestClient

from habitat import domain, server
from habitat.models import Command, CommandArgs, InspectionEvent, MissionStatus, Scenario, to_json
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


def test_save_unsupported_room_is_not_false_success():
    app = create_app(db_path=":memory:", run_loop=False)
    with TestClient(app) as c:
        headers = operator(c)
        before = c.get("/api/state").json()["state"]["properties"]
        prop = dict(before[0], rooms=["Ambiente inventado"], route=["Ambiente inventado"])
        response = c.post("/api/actions", json={"type": "SaveProperty", "property": prop}, headers=headers)
        assert response.status_code == 409, response.text
        assert c.get("/api/state").json()["state"]["properties"] == before


@pytest.mark.parametrize("binding", [{}, {"propertyId": ""}, {"propertyId": "missing"}, {"propertyId": None}])
def test_prechecks_missing_or_bad_property_never_authorize(binding):
    app = create_app(db_path=":memory:", run_loop=False)
    with TestClient(app) as c:
        headers = operator(c)
        response = c.post("/api/actions", json={"type": "SetChecks", "value": True, **binding}, headers=headers)
        assert response.status_code == 409
        assert not c.get("/api/state").json()["state"]["checks"]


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


@pytest.mark.parametrize("presence,expected_status", [
    pytest.param({}, 409, id="missing"),
    pytest.param({"presence": False}, 409, id="boolean-false"),
    pytest.param({"presence": "false"}, 422, id="string-false"),
    pytest.param({"presence": "true"}, 422, id="string-true"),
    pytest.param({"presence": ""}, 422, id="empty-string"),
    pytest.param({"presence": 0}, 422, id="integer-zero"),
    pytest.param({"presence": 1}, 422, id="integer-one"),
    pytest.param({"presence": 2}, 422, id="integer-two"),
    pytest.param({"presence": 0.0}, 422, id="float-zero"),
    pytest.param({"presence": 1.0}, 422, id="float-one"),
    pytest.param({"presence": None}, 422, id="null"),
    pytest.param({"presence": True}, 200, id="boolean-true"),
])
def test_clear_path_requires_actual_boolean_presence(presence, expected_status):
    app = create_app(db_path=":memory:", run_loop=False, allow_test_actions=False)
    with TestClient(app) as c:
        headers = operator(c)
        runtime = app.state.runtime
        state = runtime.state
        now = state.last_update_ms
        state = domain.transition(state, domain.SetScenario(Scenario.Blocked), now)
        state = domain.transition(state, domain.SetChecks(True, state.properties[0].id), now)
        state = domain.transition(state, domain.SendCommand(Command.C01, CommandArgs(property=state.properties[0])), now)
        for elapsed in (1000, 2000):
            state = domain.transition(state, domain.Tick(), now + elapsed)
        assert domain.active_mission(state).status == MissionStatus.Stuck
        assert domain.clear_path_reason(state, presence=True) == ""
        runtime.state = state
        before = to_json(state)

        response = c.post("/api/actions", json={"type": "ClearPath", **presence}, headers=headers)
        assert response.status_code == expected_status, response.text
        if expected_status != 200:
            assert "detail" in response.json()
            assert to_json(runtime.state) == before  # no despeja, apaga alertas ni agrega eventos
        else:
            assert domain.clear_path_reason(runtime.state, presence=True) != ""
            assert domain.disabled_reason(runtime.state, Command.C03, now + 2000) == ""
            assert domain.active_mission(runtime.state).status == MissionStatus.Stuck
            assert not runtime.state.movement  # sigue haciendo falta una orden C03 explícita


def test_clear_path_is_an_operator_action_even_without_test_actions(monkeypatch):
    monkeypatch.delenv("HABITAT_SIM_ENDPOINTS", raising=False)
    with TestClient(create_app(db_path=":memory:", run_loop=False)) as c:
        h = operator(c)
        r = c.post("/api/actions", json={"type": "ClearPath", "presence": True}, headers=h)
        assert r.status_code == 409  # no hay nada trabado: rechazo explícito, no 403 ni 422
        assert "trabada" in r.json()["detail"]
        assert c.post("/api/actions", json={"type": "ResolveCause"}, headers=h).status_code == 403  # sigue siendo de prueba
