"""Adaptador MuJoCo. Los tests de configuración corren siempre; los que levantan la física necesitan mujoco instalado
(requirements-mujoco.txt) y el recorrido completo, además, HABITAT_TEST_MUJOCO=1 porque tarda alrededor de un minuto."""
import math
import os

import pytest

from habitat.mujoco_robot import ESCENARIOS, cargar_ambientes, normalizar

ROOMS_OFFERED_BY_APP = ("living", "cocina", "dormitorio", "bano")


def test_room_names_are_normalized_like_the_app_writes_them():
    assert normalizar("  Baño ") == "bano"
    assert normalizar("Dormitorio 2") == "dormitorio 2"


@pytest.mark.parametrize("escenario", ESCENARIOS)
def test_every_scenario_maps_the_rooms_the_app_offers(escenario):
    ambientes = cargar_ambientes(escenario)
    for nombre in ROOMS_OFFERED_BY_APP:
        assert nombre in ambientes and ambientes[nombre].puntos and ambientes[nombre].prefijos


@pytest.mark.parametrize("escenario", ESCENARIOS)
def test_route_points_are_clear_of_walls_and_furniture(escenario):
    mujoco = pytest.importorskip("mujoco")
    import numpy as np
    from habitat.mujoco_robot import construir_modelo

    model, data = construir_modelo(escenario)
    propios = _geoms_del_robot(model)
    geomid = np.zeros(1, dtype=np.int32)
    for nombre, ambiente in cargar_ambientes(escenario).items():
        for x, y in ambiente.puntos:
            for k in range(16):
                a = 2 * math.pi * k / 16
                for z in (0.15, 0.4):
                    d = mujoco.mj_ray(model, data, np.array([x, y, z]), np.array([math.cos(a), math.sin(a), 0.0]),
                                      None, 1, -1, geomid)
                    assert d < 0 or geomid[0] in propios or d >= 0.4, f"{escenario}/{nombre} ({x}, {y}) a {d:.2f} m de algo"


@pytest.mark.skipif(os.environ.get("HABITAT_TEST_MUJOCO") != "1", reason="recorrido físico lento; HABITAT_TEST_MUJOCO=1")
def test_g1_walks_the_first_room_and_sees_obstacles():
    pytest.importorskip("mujoco")
    from habitat.mujoco_robot import Simulacion

    sim = Simulacion("depto_2_ambientes", tiempo_real=False)
    ambiente = cargar_ambientes("depto_2_ambientes")["living"]
    sim.modo("inspeccionar")
    cobertura, vistos = sim.inspeccionar("m-1/Living", ambiente)
    for _ in range(int(90 / sim.control_dt)):
        sim.paso()
        cobertura, vistos = sim.inspeccionar("m-1/Living", ambiente)
        if cobertura >= 1.0:
            break
    assert cobertura == 1.0
    assert not sim.caido
    assert vistos and all(v.startswith("living") for v in vistos)


def _geoms_del_robot(model):
    from habitat.mujoco_robot import cargar_nav
    return cargar_nav().geoms_del_robot(model)


class FakeSim:
    """Simulacion sin física: registra los modos pedidos y devuelve la cobertura que se le fije."""

    def __init__(self):
        self.caido = False
        self.modos = []
        self.cobertura, self.vistos = 0.5, ["living_sofa"]
        self.reinicios = 0

    def modo(self, modo):
        self.modos.append(modo)

    def inspeccionar(self, clave, ambiente):
        self.clave = clave
        return self.cobertura, self.vistos

    def reiniciar(self):
        self.reinicios += 1
        self.caido = False

    def incidente(self):
        return None

    def llego_a_inicio(self):
        return self.en_inicio


def _running():
    from tests.test_robot_port import running_state
    return running_state()


def _robot(sim):
    from habitat.mujoco_robot import MuJoCoRobot
    return MuJoCoRobot("depto_2_ambientes", sim=sim)


def test_advance_reports_coverage_and_obstacles_from_the_simulation():
    from habitat import domain
    sim, s = FakeSim(), _running()
    live = domain.active_mission(s)
    step = _robot(sim).advance(s, live)
    assert step.coverage == 0.5 and "living_sofa" in step.object_ids
    assert sim.clave == f"{live.id}/{live.property.route[live.index]}"


def test_room_missing_from_the_scenario_is_never_reported_as_inspected():
    import copy
    from habitat import domain
    from habitat.robot import Incident
    sim, s = FakeSim(), _running()
    live = copy.deepcopy(domain.active_mission(s))
    live.property.route[live.index] = "Altillo"
    live.rooms["Altillo"] = copy.deepcopy(live.rooms[live.property.rooms[0]])
    live.rooms["Altillo"].coverage = 0.0
    robot = _robot(sim)
    assert robot.advance(s, live).coverage == 0.0
    assert robot.incident() == Incident.Blocked
    assert robot.incident() is None
    # tras resolver la causa y reanudar, el ambiente sigue sin existir: se vuelve a trabar (no queda "en curso")
    robot.advance(s, live)
    assert robot.incident() == Incident.Blocked


def test_battery_drains_one_percent_every_five_seconds():
    from habitat import domain
    sim, s = FakeSim(), _running()
    robot, live = _robot(sim), domain.active_mission(s)
    start = s.battery
    for _ in range(10):  # advance se llama una vez por segundo
        s.battery = robot.advance(s, live).battery
    assert s.battery == start - 2


def test_sync_translates_domain_state_to_robot_modes():
    from habitat import domain
    from habitat.models import MissionStatus, RobotState
    sim, s = FakeSim(), _running()
    robot = _robot(sim)
    robot.sync(s)
    domain.active_mission(s).status = MissionStatus.Paused
    robot.sync(s)
    domain.active_mission(s).status = MissionStatus.Returning
    robot.sync(s)
    domain.active_mission(s).status = MissionStatus.Cancelled  # sin inspección activa
    robot.sync(s)
    s.robot = RobotState.Fallen
    robot.sync(s)
    assert sim.modos == ["inspeccionar", "quieto", "regresar", "quieto", "quieto"]


def test_robot_stops_when_the_link_is_lost():
    sim, s = FakeSim(), _running()
    s.link = False
    _robot(sim).sync(s)
    assert sim.modos == ["quieto"]


def test_returned_means_the_simulated_robot_is_at_p():
    sim = FakeSim()
    sim.en_inicio = False
    robot = _robot(sim)
    assert not robot.returned(None)
    sim.en_inicio = True
    assert robot.returned(None)


def test_recovered_robot_is_stood_up_again():
    from habitat.models import RobotState
    from habitat.seed import demo_state
    sim = FakeSim()
    sim.caido = True
    s = demo_state()
    s.robot = RobotState.Ready
    _robot(sim).sync(s)
    assert sim.reinicios == 1 and sim.modos[-1] == "quieto"


def test_presential_recovery_puts_a_stopped_robot_back_at_p():
    from habitat.models import RobotState
    from habitat.seed import demo_state
    sim = FakeSim()
    robot = _robot(sim)
    s = demo_state()
    s.robot = RobotState.Stopped
    robot.sync(s)
    s.robot = RobotState.Ready
    robot.sync(s)
    robot.sync(s)
    assert sim.reinicios == 1


def test_physics_thread_failure_is_reported_as_a_robot_failure_not_hidden():
    import threading
    from habitat.mujoco_robot import Simulacion
    from habitat.robot import Incident

    sim = Simulacion.__new__(Simulacion)  # sin física: solo el bucle y el estado compartido
    sim._lock, sim.caido, sim._bloqueo, sim._pedido_reinicio = threading.Lock(), False, False, False
    sim._tiempo_real = False

    def explota():
        raise RuntimeError("física inestable")

    sim.paso = explota
    sim._bucle(False)  # no debe propagar ni morir en silencio
    assert sim.incidente() == Incident.Fall


def test_reached_tolerance_covers_where_the_walking_controller_stalls():
    """nav_velocity_command deja de dar pasos con |cmd| < 0.1 (navigation_gait_phase): con kp_lin 0.5 y la rampa
    entre goal_tolerance y slow_radius eso ocurre a ~arrival_radius. "Llegó" tiene que incluir ese punto."""
    import yaml
    from habitat.mujoco_robot import MARGEN_LLEGADA, RAIZ
    cfg = yaml.safe_load(open(RAIZ / "policy" / "deploy.yaml"))["observations"]["navigation_velocity_commands"]["params"]
    llegada = yaml.safe_load(open(RAIZ / "g1_nav_config.yaml"))["arrival_radius"]
    d = llegada + MARGEN_LLEGADA
    rampa = min(max((d - cfg["goal_tolerance"]) / (cfg["slow_radius"] - cfg["goal_tolerance"]), 0.0), 1.0)
    assert cfg["kp_lin"] * d * rampa >= 0.1  # a esa distancia todavía camina: el robot llega a entrar en el margen


@pytest.mark.parametrize("escenario", ESCENARIOS)
def test_scenario_publishes_display_names_of_its_rooms(escenario):
    nombres = _robot_for(escenario).available_rooms()
    assert "Baño" in nombres and "Living" in nombres
    assert all(n == n.strip() and n[0].isupper() for n in nombres)


def _robot_for(escenario):
    from habitat.mujoco_robot import MuJoCoRobot
    return MuJoCoRobot(escenario, sim=FakeSim())
