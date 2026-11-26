"""Seguridad del robot (auditoría final): detención siempre disponible, rechazos explícitos y watchdog del operador."""
import asyncio

from fastapi.testclient import TestClient

from habitat import domain, server
from habitat.domain import SendCommand, Tick
from habitat.models import AlertKind, Command, CommandArgs, MissionStatus, OrderStatus, Property, now_ms
from habitat.robot import SimulatedRobot
from habitat.seed import demo_state
from habitat.server import Runtime, create_app
from habitat.store import Store
from tests.conftest import operator

T = 1_700_000_000_000


def running(t=T):
    s = demo_state(t)
    s = domain.transition(s, domain.SetChecks(True, s.properties[0].id), t)
    s = domain.transition(s, SendCommand(Command.C01, CommandArgs(property=s.properties[0])), t)
    for _ in range(6):
        t += 500
        s = domain.transition(s, Tick(), t)
    return s, t


def test_stop_is_available_even_with_another_order_pending():
    s, t = running()
    s = domain.transition(s, SendCommand(Command.C02), t)  # pausa pendiente de respuesta del robot
    assert any(o.status == OrderStatus.Pending for o in s.orders)
    assert domain.disabled_reason(s, Command.C06, t, CommandArgs(confirmed=True)) == ""
    assert domain.disabled_reason(s, Command.C05, t, CommandArgs(confirmed=True)) != ""  # el resto sí espera


def test_rejected_command_is_an_explicit_error_not_a_silent_200():
    with TestClient(create_app(db_path=":memory:", run_loop=False)) as c:
        r = c.post("/api/actions", json={"type": "SendCommand", "command": "C02", "args": {}}, headers=operator(c))
        assert r.status_code == 409
        assert "inspección" in r.json()["detail"]


def test_invalid_property_is_an_explicit_error():
    with TestClient(create_app(db_path=":memory:", run_loop=False)) as c:
        bad = {"id": "p-x", "name": "X", "address": "Calle 1", "rooms": [], "route": []}
        r = c.post("/api/actions", json={"type": "SaveProperty", "property": bad}, headers=operator(c))
        assert r.status_code == 409 and r.json()["detail"]


class ModeRobot(SimulatedRobot):
    last_link = None

    def sync(self, state):
        self.last_link = state.link


def test_watchdog_stops_the_robot_when_the_operator_app_disappears(monkeypatch):
    monkeypatch.setattr(server, "CLIENT_TIMEOUT_MS", 1_000)
    robot = ModeRobot()
    runtime = Runtime(Store(":memory:"), robot)
    runtime.state, _ = running(now_ms() - 5_000)
    runtime.last_client_ms = now_ms() - 2_000  # la app dejó de hablar hace 2 s y no hay WebSocket
    asyncio.run(runtime.tick())
    assert runtime.state.link is False
    assert robot.last_link is False  # el adaptador recibe el enlace caído y frena (MuJoCoRobot pasa a "quieto")
    assert any(a.active and a.kind == AlertKind.LINK_LOST for a in runtime.state.alerts)

    runtime.client_seen()  # la app vuelve: se reconcilia y la inspección queda en pausa, sin moverse sola
    assert runtime.state.link is True
    assert domain.active_mission(runtime.state).status == MissionStatus.Paused


def test_watchdog_does_not_fire_while_the_app_is_connected(monkeypatch):
    monkeypatch.setattr(server, "CLIENT_TIMEOUT_MS", 1_000)
    runtime = Runtime(Store(":memory:"), SimulatedRobot())
    runtime.state, _ = running(now_ms() - 5_000)
    runtime.last_client_ms = now_ms() - 2_000
    runtime.ws_clients = 1  # la telemetría está abierta: la app sigue ahí
    asyncio.run(runtime.tick())
    assert runtime.state.link is True


def test_only_the_operator_counts_as_heartbeat_not_any_reader():
    app = create_app(db_path=":memory:", run_loop=False)
    runtime = app.state.runtime
    with TestClient(app) as c:
        h = operator(c)
        runtime.last_client_ms = 0
        c.get("/api/state")  # un curl, un monitoreo o el sondeo de descubrimiento no son el operador
        c.post("/api/actions", json={"type": "SetChecks", "value": True})  # ni una orden sin sesión (401)
        assert runtime.last_client_ms == 0
        c.post("/api/actions", json={"type": "SetChecks", "value": True, "propertyId": runtime.state.properties[0].id}, headers=h)  # la del operador sí
        assert runtime.last_client_ms > 0
