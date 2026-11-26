"""Trazabilidad: cada inspección guarda quién la inició (el operador de la sesión vigente al aceptarse C01)."""
from fastapi.testclient import TestClient

from habitat import domain
from habitat.domain import SendCommand, Tick
from habitat.models import Command, CommandArgs, now_ms, state_from_json, to_json
from habitat.seed import demo_state
from habitat.server import create_app
from tests.conftest import operator

T0 = 1_700_000_000_000


def started(args: CommandArgs):
    s = domain.transition(demo_state(T0), domain.SetChecks(True, args.property.id), T0)
    s = domain.transition(s, SendCommand(Command.C01, args), T0)
    return domain.transition(s, Tick(), T0 + 1_000)  # el robot acepta la orden


def test_c01_records_the_operator_of_the_order():
    s = demo_state(T0)
    m = started(CommandArgs(property=s.properties[0], operator="Martina")).missions[-1]
    assert m.operator == "Martina"


def test_without_operator_the_mission_has_none():
    s = demo_state(T0)
    assert started(CommandArgs(property=s.properties[0])).missions[-1].operator is None
    assert all(m.operator is None for m in s.missions)  # el historial de ejemplo no tiene operador


def test_old_stored_states_without_operator_still_load():
    s = started(CommandArgs(property=demo_state(T0).properties[0], operator="Martina"))
    data = to_json(s)
    assert data["missions"][-1]["operator"] == "Martina"
    assert state_from_json(data).missions[-1].operator == "Martina"
    for m in data["missions"]:
        m.pop("operator")  # estado guardado antes de este campo
    assert state_from_json(data).missions[-1].operator is None


def test_server_stamps_the_session_operator_and_report_includes_it():
    app = create_app(db_path=":memory:", run_loop=False)
    runtime = app.state.runtime
    with TestClient(app) as c:
        h = operator(c, "Martina")
        prop = c.get("/api/state").json()["state"]["properties"][0]
        c.post("/api/actions", json={"type": "SetChecks", "value": True, "propertyId": prop["id"]}, headers=h)
        # Lo que mande el cliente no cuenta: el operador sale de la sesión, no del cuerpo.
        args = {"property": prop, "operator": "Impostor"}
        assert c.post("/api/actions", json={"type": "SendCommand", "command": "C01", "args": args}, headers=h).status_code == 200
        runtime.state = domain.transition(runtime.state, Tick(), now_ms() + 1_500)
        m = c.get("/api/state").json()["state"]["missions"][-1]
        assert m["operator"] == "Martina"
        assert c.get(f"/api/missions/{m['id']}/report").json()["operator"] == "Martina"
        assert c.get("/api/missions/m-1/report").json()["operator"] is None
