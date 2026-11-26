import time

from fastapi.testclient import TestClient

from habitat.server import create_app
from tests.conftest import operator


def make_client():
    return TestClient(create_app(db_path=":memory:", run_loop=True))


def test_health_and_state():
    with make_client() as c:
        assert c.get("/api/health").json()["ok"] is True
        snap = c.get("/api/state").json()
        assert len(snap["state"]["properties"]) == 3 and snap["state"]["battery"] == 92


def test_unknown_action_is_422_and_missing_mission_404():
    with make_client() as c:
        assert c.post("/api/actions", json={"type": "Nope"}, headers=operator(c)).status_code == 422
        assert c.get("/api/missions/zzz/report").status_code == 404


def test_full_inspection_over_http():
    with make_client() as c:
        h = operator(c)
        prop = c.get("/api/state").json()["state"]["properties"][0]
        c.post("/api/actions", json={"type": "SetChecks", "value": True, "propertyId": prop["id"]}, headers=h)
        r = c.post("/api/actions", json={"type": "SendCommand", "command": "C01", "args": {"property": prop}}, headers=h).json()
        assert r["state"]["orders"][-1]["status"] == "Pending"
        time.sleep(2.2)  # el robot acepta y empieza a avanzar
        st = c.get("/api/state").json()["state"]
        assert st["missions"][-1]["status"] == "Running" and st["robot"] == "Busy"


def test_test_actions_can_be_disabled():
    with TestClient(create_app(db_path=":memory:", run_loop=False, allow_test_actions=False)) as c:
        assert c.post("/api/actions", json={"type": "SimulateFall"}, headers=operator(c)).status_code == 403


def test_websocket_streams_snapshots():
    with make_client() as c, c.websocket_connect("/ws/telemetry") as ws:
        a = ws.receive_json()
        b = ws.receive_json()
        assert b["serverNowMs"] >= a["serverNowMs"] and "state" in a


def test_restart_with_live_inspection_aborts_it(tmp_path):
    from habitat import domain
    from habitat.models import CommandArgs, MissionStatus, RobotState, now_ms

    db = str(tmp_path / "h.db")
    first = create_app(db_path=db, run_loop=False).state.runtime
    t = now_ms()
    s = domain.transition(first.state, domain.SetChecks(True, first.state.properties[0].id), t)
    s = domain.transition(s, domain.SendCommand(domain.Command.C01, CommandArgs(property=s.properties[0])), t)
    for i in range(1, 6):  # el robot acepta la orden y la misión queda en curso
        s = domain.transition(s, domain.Tick(), t + i * 500)
    assert domain.active_mission(s) is not None
    first.store.save(s)

    second = create_app(db_path=db, run_loop=False).state.runtime
    assert domain.active_mission(second.state) is None
    assert second.state.missions[-1].status == MissionStatus.Aborted
    assert second.state.robot == RobotState.Stopped
