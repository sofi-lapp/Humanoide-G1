"""El servidor le avisa al robot cada estado decidido (sync) y convierte sus incidentes físicos en acciones del dominio."""
import asyncio

from habitat import domain
from habitat.domain import SendCommand, Tick
from habitat.models import AlertKind, Command, CommandArgs, MissionStatus, RobotState, now_ms
from habitat.robot import Incident, SimulatedRobot
from habitat.seed import demo_state
from habitat.server import Runtime
from habitat.store import Store


class FakeRobot(SimulatedRobot):
    name = "falso"

    def __init__(self):
        self.synced = []
        self.pending = None

    def sync(self, state):
        self.synced.append(state.robot)

    def incident(self):
        pending, self.pending = self.pending, None
        return pending


def running_state():
    """Estado con una inspección en curso y movimiento verificado."""
    t = now_ms() - 10_000
    s = demo_state(t)
    s = domain.transition(s, domain.SetChecks(True, s.properties[0].id), t)
    s = domain.transition(s, SendCommand(Command.C01, CommandArgs(property=s.properties[0])), t)
    for _ in range(6):
        t += 500
        s = domain.transition(s, Tick(), t)
    assert domain.active_mission(s).status == MissionStatus.Running and s.movement
    return s


def make_runtime(robot):
    runtime = Runtime(Store(":memory:"), robot)
    runtime.state = running_state()
    return runtime


def test_tick_and_dispatch_sync_the_robot():
    robot = FakeRobot()
    runtime = make_runtime(robot)
    asyncio.run(runtime.tick())
    asyncio.run(runtime.dispatch(SendCommand(Command.C02)))
    assert len(robot.synced) == 2


def test_fall_reported_by_robot_aborts_the_inspection():
    robot = FakeRobot()
    runtime = make_runtime(robot)
    live_id = domain.active_mission(runtime.state).id
    robot.pending = Incident.Fall
    asyncio.run(runtime.tick())
    mission = next(m for m in runtime.state.missions if m.id == live_id)
    assert mission.status == MissionStatus.Aborted
    assert runtime.state.robot == RobotState.Fallen
    assert robot.synced[-1] == RobotState.Fallen


def test_fall_is_not_applied_twice():
    robot = FakeRobot()
    runtime = make_runtime(robot)
    robot.pending = Incident.Fall
    asyncio.run(runtime.tick())
    alerts = len(runtime.state.alerts)
    robot.pending = Incident.Fall
    asyncio.run(runtime.tick())
    assert len(runtime.state.alerts) == alerts


def test_blocked_path_reported_by_robot_leaves_the_inspection_stuck():
    robot = FakeRobot()
    runtime = make_runtime(robot)
    robot.pending = Incident.Blocked
    asyncio.run(runtime.tick())
    assert domain.active_mission(runtime.state).status == MissionStatus.Stuck
    assert not runtime.state.movement


class SlowReturnRobot(SimulatedRobot):
    """Robot que tarda en volver a P: el dominio no puede dar la inspección por terminada antes."""

    def __init__(self):
        self.home = False

    def returned(self, state):
        return self.home


def test_inspection_completes_only_when_the_robot_is_back_at_p():
    robot = SimulatedRobot()
    t = now_ms()
    s = demo_state(t)
    s = domain.transition(s, domain.SetChecks(True, s.properties[0].id), t)
    s = domain.transition(s, SendCommand(Command.C01, CommandArgs(property=s.properties[0])), t)
    while domain.active_mission(s) is None or domain.active_mission(s).status != MissionStatus.Returning:
        t += 500
        s = domain.transition(s, Tick(), t, robot)
    slow = SlowReturnRobot()
    for _ in range(6):
        t += 500
        s = domain.transition(s, Tick(), t, slow)
    assert domain.active_mission(s).status == MissionStatus.Returning
    slow.home = True
    for _ in range(3):
        t += 500
        s = domain.transition(s, Tick(), t, slow)
    assert s.missions[-1].status == MissionStatus.Completed and s.location == "P"


def test_blocked_while_returning_ends_incomplete_with_robot_stopped_out_of_p():
    robot = SimulatedRobot()
    t = now_ms()
    s = demo_state(t)
    s = domain.transition(s, domain.SetChecks(True, s.properties[0].id), t)
    s = domain.transition(s, SendCommand(Command.C01, CommandArgs(property=s.properties[0])), t)
    while domain.active_mission(s) is None or domain.active_mission(s).status != MissionStatus.Returning:
        t += 500
        s = domain.transition(s, Tick(), t, robot)
    s = domain.transition(s, domain.BlockPath(), t, SlowReturnRobot())
    mission = s.missions[-1]
    assert domain.active_mission(s) is None and mission.status == MissionStatus.Incomplete
    assert s.robot == RobotState.Stopped and s.location != "P"
    assert any(a.active and a.kind == AlertKind.RETURN_BLOCKED for a in s.alerts)
    s = domain.transition(s, domain.Recover(presence=True), t)
    assert s.robot == RobotState.Ready


def _returning_state(robot):
    t = now_ms()
    s = demo_state(t)
    s = domain.transition(s, domain.SetChecks(True, s.properties[0].id), t)
    s = domain.transition(s, SendCommand(Command.C01, CommandArgs(property=s.properties[0])), t)
    while domain.active_mission(s) is None or domain.active_mission(s).status != MissionStatus.Returning:
        t += 500
        s = domain.transition(s, Tick(), t, SimulatedRobot())
    return s, t


def test_reconnecting_during_return_reports_where_the_robot_really_is():
    away = SlowReturnRobot()
    s, t = _returning_state(away)
    s = domain.transition(s, domain.SetNetwork(False), t, away)
    s = domain.transition(s, domain.SetNetwork(True), t + 3000, away)
    assert s.missions[-1].status == MissionStatus.Incomplete
    assert s.location == "Fuera del punto seguro"

    home = SlowReturnRobot()
    home.home = True
    s, t = _returning_state(home)
    s = domain.transition(s, domain.SetNetwork(False), t, home)
    s = domain.transition(s, domain.SetNetwork(True), t + 3000, home)
    assert s.location == "P"


def test_presential_recovery_leaves_the_robot_at_p():
    s = running_state()
    t = now_ms()
    s = domain.transition(s, domain.SimulateFall(), t)
    assert s.location != "P"
    s = domain.transition(s, domain.Recover(presence=True), t)
    assert s.robot == RobotState.Ready and s.location == "P"
