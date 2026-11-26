"""Sesión de operador único: solo quien la abrió manda órdenes; el resto puede mirar."""
from fastapi.testclient import TestClient

from habitat import server
from habitat.server import create_app
from tests.conftest import operator

CHECKS = {"type": "SetChecks", "value": True, "propertyId": "p-demo-1"}
OTHER = "telefono-ajeno-0002"


def session(c, name, device=OTHER, **extra):
    return c.post("/api/session", json={"operator": name, "deviceId": device, **extra})


def client():
    return TestClient(create_app(db_path=":memory:", run_loop=False))


def test_open_session_returns_token_and_operator():
    with client() as c:
        r = session(c, "  Martina ")
        assert r.status_code == 200
        assert r.json()["operator"] == "Martina" and len(r.json()["token"]) >= 16


def test_invalid_operator_name_is_422():
    with client() as c:
        assert session(c, "M").status_code == 422
        assert session(c, "x" * 41).status_code == 422
        assert c.post("/api/session", json={}).status_code == 422


def test_device_id_is_required():
    with client() as c:
        for body in ({"operator": "Martina"}, {"operator": "Martina", "deviceId": "corto"},
                     {"operator": "Martina", "deviceId": 12345678}, {"operator": "Martina", "deviceId": "x" * 129}):
            r = c.post("/api/session", json=body)
            assert r.status_code == 422, body
        assert r.json()["detail"] == "Falta el identificador de este dispositivo: actualizá la app."


def test_second_operator_is_rejected_while_the_first_is_alive():
    with client() as c:
        operator(c, "Martina")
        r = session(c, "Lucas")
        assert r.status_code == 409
        assert r.json()["detail"] == "El robot lo está operando Martina desde otro dispositivo."


def test_same_device_reopens_and_the_old_token_stops_working():
    with client() as c:
        old = operator(c, "Martina")
        new = operator(c, "martina")  # la app se reinició en el mismo teléfono
        assert old != new
        assert c.post("/api/actions", json=CHECKS, headers=old).status_code == 409
        assert c.post("/api/actions", json=CHECKS, headers=new).status_code == 200


def test_same_name_from_another_device_cannot_take_the_robot():
    # El nombre es público (GET /api/state): no alcanza para quitarle el robot a quien lo opera.
    with client() as c:
        h = operator(c, "Martina")
        r = session(c, "MARTINA")
        assert r.status_code == 409
        assert r.json()["detail"] == "El robot lo está operando Martina desde otro dispositivo."
        assert c.post("/api/actions", json=CHECKS, headers=h).status_code == 200  # la sesión original sigue


def test_device_id_never_leaves_the_server(caplog):
    with client() as c:
        caplog.set_level("DEBUG")
        r = session(c, "Martina", device="secreto-del-telefono")
        assert "secreto" not in r.text
        assert "secreto" not in c.get("/api/state").text
        with c.websocket_connect("/ws/telemetry") as ws:
            assert "secreto" not in str(ws.receive_json())
        assert "secreto" not in caplog.text


def test_expired_session_can_be_taken(monkeypatch):
    monkeypatch.setattr(server, "SESSION_TTL_MS", 1_000)
    app = create_app(db_path=":memory:", run_loop=False)
    with TestClient(app) as c:
        old = operator(c, "Martina")
        app.state.runtime.session.last_seen_ms -= 2_000  # Martina dejó de dar señales
        operator(c, "Lucas", device=OTHER)
        r = c.post("/api/actions", json=CHECKS, headers=old)
        assert r.status_code == 409 and "Lucas" in r.json()["detail"]


def test_pairing_code_is_required_when_configured(monkeypatch):
    monkeypatch.setenv("HABITAT_PAIRING_CODE", "4242")
    with client() as c:
        r = session(c, "Martina")
        assert r.status_code == 401 and r.json()["detail"] == "Código de emparejamiento incorrecto."
        assert session(c, "Martina", code="1111").status_code == 401
        assert session(c, "Martina", code="4242").status_code == 200


def test_actions_require_the_operator_token():
    with client() as c:
        r = c.post("/api/actions", json=CHECKS)
        assert r.status_code == 401
        assert r.json()["detail"] == "Sesión de operador requerida: conectate desde la app."
        operator(c, "Martina")
        assert c.post("/api/actions", json=CHECKS).status_code == 401
        assert c.post("/api/actions", json=CHECKS, headers={"X-Habitat-Session": "trucho"}).status_code == 409


def test_delete_releases_the_session():
    with client() as c:
        h = operator(c, "Martina")
        assert c.delete("/api/session", headers={"X-Habitat-Session": "trucho"}).status_code == 401
        assert c.delete("/api/session", headers=h).status_code == 204
        assert c.post("/api/actions", json=CHECKS, headers=h).status_code == 401
        assert session(c, "Lucas").status_code == 200  # quedó libre


def test_snapshot_shows_the_operator():
    with client() as c:
        assert c.get("/api/state").json()["operator"] is None
        operator(c, "Martina")
        assert c.get("/api/state").json()["operator"] == "Martina"


def test_read_endpoints_stay_open_for_watchers():
    with client() as c:
        operator(c, "Martina")
        assert c.get("/api/health").status_code == 200
        assert c.get("/api/state").status_code == 200
        with c.websocket_connect("/ws/telemetry") as ws:
            assert ws.receive_json()["operator"] == "Martina"


def test_only_the_operator_websocket_counts_as_presence():
    app = create_app(db_path=":memory:", run_loop=False)
    runtime = app.state.runtime
    with TestClient(app) as c:
        token = operator(c, "Martina")["X-Habitat-Session"]
        with c.websocket_connect("/ws/telemetry") as ws:  # alguien que mira
            ws.receive_json()
            assert runtime.ws_clients == 0
        runtime.session.last_seen_ms = 0
        with c.websocket_connect(f"/ws/telemetry?session={token}") as ws:
            ws.receive_json()
            assert runtime.ws_clients == 1
            assert runtime.session.last_seen_ms > 0  # la telemetría del operador renueva su sesión
