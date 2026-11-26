from habitat import domain
from habitat.domain import SendCommand, Tick
from habitat.models import (
    AlertKind, AlertSeverity, Command, CommandArgs, MissionStatus, OrderStatus, RobotState, Scenario,
    state_from_json, to_json,
)
from habitat.seed import demo_state

T0 = 1_700_000_000_000


def run(state, t, seconds, step=500):
    """Avanza el reloj `seconds` segundos con ticks cada `step` ms; devuelve (estado, tiempo)."""
    end = t + int(seconds * 1000)
    while t < end:
        t += step
        state = domain.transition(state, Tick(), t)
    return state, t


def start(scenario=Scenario.Normal, t=T0):
    s = demo_state(t)
    s = domain.transition(s, domain.SetScenario(scenario), t)
    s = domain.transition(s, domain.SetChecks(True), t)
    prop = s.properties[0]
    return domain.transition(s, SendCommand(Command.C01, CommandArgs(property=prop)), t), t


def test_start_blocked_without_checks():
    s = demo_state(T0)
    reason = domain.disabled_reason(s, Command.C01, T0, CommandArgs(property=s.properties[0]))
    assert "comprobaciones" in reason


def test_normal_flow_completes_and_reports():
    s, t = start()
    s, t = run(s, t, 60)
    m = s.missions[-1]
    assert m.status == MissionStatus.Completed
    assert s.robot == RobotState.Ready and s.location == "P"
    rep = domain.compute_report(m)
    assert rep["progress"] == 100 and rep["verdict"] == "dentro del umbral simulado"
    assert rep["totalObstacles"] == 4  # 1 + 2 + 0 + 1
    assert s.orders[-1].status == OrderStatus.Confirmed


def test_excess_obstacles_is_unfavorable():
    s, t = start(Scenario.ExcessObstacles)
    s, t = run(s, t, 60)
    assert domain.compute_report(s.missions[-1])["verdict"] == "desfavorable"


def test_blocked_blocks_resume_until_cause_resolved():
    s, t = start(Scenario.Blocked)
    s, t = run(s, t, 8)
    assert s.missions[-1].status == MissionStatus.Stuck
    assert domain.disabled_reason(s, Command.C03, t) != ""
    s = domain.transition(s, domain.ResolveCause(), t)
    assert domain.disabled_reason(s, Command.C03, t) == ""


def test_rejected_order_is_not_resent():
    s, t = start()
    s, t = run(s, t, 3)
    s = domain.transition(s, domain.RejectNext(), t)
    s = domain.transition(s, SendCommand(Command.C02), t)
    s, t = run(s, t, 3)
    pause = [o for o in s.orders if o.command == Command.C02]
    assert len(pause) == 1 and pause[0].status == OrderStatus.Rejected
    assert s.missions[-1].status == MissionStatus.Running


def test_pending_order_times_out_after_5s_when_link_cut():
    s, t = start()
    s, t = run(s, t, 3)
    s = domain.transition(s, SendCommand(Command.C02), t)
    s = domain.transition(s, domain.SetNetwork(False), t)
    s, t = run(s, t, 6)
    pause = [o for o in s.orders if o.command == Command.C02][0]
    assert pause.status == OrderStatus.NoResponse


def test_telemetry_freshness_zones():
    s = demo_state(T0)
    assert domain.freshness(s, T0 + 2_900) == "Recent"
    assert domain.freshness(s, T0 + 3_000) == "Stale"
    assert domain.freshness(s, T0 + 10_000) == "Disconnected"


def test_destructive_commands_need_confirmation():
    s, t = start()
    s, t = run(s, t, 3)
    for c in (Command.C04, Command.C05, Command.C06):
        assert "confirmación" in domain.disabled_reason(s, c, t)
        assert domain.disabled_reason(s, c, t, CommandArgs(confirmed=True)) == ""


def test_fall_aborts_and_requires_presence_to_recover():
    s, t = start()
    s, t = run(s, t, 3)
    s = domain.transition(s, domain.SimulateFall(), t)
    assert s.robot == RobotState.Fallen and s.missions[-1].status == MissionStatus.Aborted
    assert any(a.severity == AlertSeverity.Critical and a.active for a in s.alerts)
    s2 = domain.transition(s, domain.Recover(False), t)
    assert s2.robot == RobotState.Fallen
    s3 = domain.transition(s, domain.Recover(True), t)
    assert s3.robot == RobotState.Ready


def test_critical_alert_ack_needs_presence():
    s, t = start()
    s = domain.transition(s, domain.SimulateFall(), t)
    alert = [a for a in s.alerts if a.severity == AlertSeverity.Critical and not a.acknowledged][-1]
    assert domain.disabled_reason(s, Command.C07, t, CommandArgs(alert_id=alert.id)) != ""
    assert domain.disabled_reason(s, Command.C07, t, CommandArgs(alert_id=alert.id, presence=True)) == ""


def test_json_roundtrip():
    s, t = start()
    s, t = run(s, t, 5)
    assert to_json(state_from_json(to_json(s))) == to_json(s)


def test_alert_kind_round_trips_and_defaults_to_other():
    s, t = start(Scenario.LowBattery)
    s, t = run(s, t, 3)
    low = next(a for a in s.alerts if a.kind == AlertKind.BATTERY_LOW)
    data = to_json(s)
    assert any(a["kind"] == "BATTERY_LOW" for a in data["alerts"])
    for a in data["alerts"]:  # estado guardado antes de `kind`
        del a["kind"]
    assert all(a.kind == AlertKind.OTHER for a in state_from_json(data).alerts)
    assert state_from_json(to_json(s)).alerts == s.alerts and low.active


def test_rules_use_the_alert_kind_not_its_text():
    s, t = start(Scenario.LowBattery)
    s, t = run(s, t, 3)
    s = domain.transition(s, SendCommand(Command.C02), t)
    s, t = run(s, t, 2)
    for a in s.alerts:  # el texto puede cambiar sin tocar las reglas
        a.text = "otro texto"
    # La batería baja no bloquea reanudar; se recarga y se apaga por su tipo.
    assert domain.disabled_reason(s, Command.C03, t) == ""
    s = domain.transition(s, domain.SetBattery(80), t)
    assert not any(a.active and a.kind == AlertKind.BATTERY_LOW for a in s.alerts)


def test_reasons_use_voseo_with_the_same_text_as_the_app():
    s = demo_state(T0)  # mismos textos que HabitatDomainParityTest
    assert domain.disabled_reason(s, Command.C01, T0) == "Completá las comprobaciones previas explícitas."
    assert domain.disabled_reason(s, Command.C07, T0) == "Seleccioná una alerta existente."


def test_report_progress_rounds_half_up_like_the_app():
    # round() de Python redondea al par (12.5 -> 12, 37.5 -> 38); la app (roundToInt) siempre hacia arriba.
    from habitat.models import Mission, Property, RoomResult
    prop = Property("p", "Casa", "Calle 123", ["A", "B", "C", "D"])
    for coverage, expected in ((0.5, 13), (1.5, 38)):
        rooms = {"A": RoomResult(coverage=min(coverage, 1.0)), "B": RoomResult(coverage=max(coverage - 1.0, 0.0)),
                 "C": RoomResult(), "D": RoomResult()}
        m = Mission("m", prop, Scenario.Normal, MissionStatus.Running, rooms, 0, T0)
        assert domain.compute_report(m)["progress"] == expected
