"""Adaptador MuJoCo: el G1 del simulador recorre de verdad el departamento cuando el dominio se lo pide.

El dominio no cambia: sigue llamando a `advance` una vez por segundo. Lo que cambia es de dónde salen los datos:
  - cobertura: fracción de los puntos del ambiente (escenarios/<escenario>/ambientes.yaml) que el robot alcanzó;
  - obstáculos: muebles del ambiente que el LiDAR vio a RADIO_OBSTACULO o menos del robot;
  - incidentes: caída (torso inclinado o bajo) y paso bloqueado (BLOQUEO_S sin acercarse al punto, o un ambiente
    que el escenario no tiene: nunca se informa como recorrido);
  - seguridad: sin enlace el robot se queda quieto, y la inspección se cierra recién cuando el robot está en P.

La física corre en un hilo propio a tiempo real (control a 50 Hz), porque la política de caminata no puede esperar
al tick de 1 s del servidor. Reutiliza la caminata, el mapa y el planificador de launch_g1_nav.py (raíz del repo).

Uso:  HABITAT_ROBOT=mujoco HABITAT_ESCENARIO=depto_3_ambientes uvicorn habitat.server:app
      HABITAT_VISOR=1 abre la ventana de MuJoCo (en macOS, lanzar con `mjpython -m uvicorn ...`).
"""
from __future__ import annotations

import logging
import math
import sys
import threading
import time
import unicodedata
from dataclasses import dataclass
from pathlib import Path
from typing import Optional

import yaml

from . import domain
from .models import DomainState, Mission, MissionStatus, RobotState
from .robot import Advance, Incident

log = logging.getLogger(__name__)

RAIZ = Path(__file__).resolve().parents[2]
ESCENARIOS = ("depto_2_ambientes", "depto_3_ambientes", "depto_4_ambientes")
INICIO = (0.0, 0.0)            # punto seguro P: donde arranca el robot
RADIO_OBSTACULO = 0.8          # m: un mueble cuenta como obstáculo si el LiDAR lo ve a esta distancia o menos
ALTURAS_LIDAR = (0.15, 0.4)    # m: el corte bajo encuentra cajas y bolsas; ninguno de los dos ve alfombras
BLOQUEO_S = 25.0               # s de simulación sin acercarse AVANCE_MINIMO al punto => paso bloqueado
AVANCE_MINIMO = 0.25           # m
MARGEN_LLEGADA = 0.15         # m sobre arrival_radius: el controlador se frena justo en ese radio (ver test)
ALTURA_CAIDO = 0.45            # m: con el torso más bajo que esto el robot está en el piso
DESCARGA_CADA = 5              # llamadas a advance (s): una inspección real dura minutos, no los ~16 s del simulado


@dataclass(frozen=True)
class Ambiente:
    prefijos: tuple[str, ...]
    puntos: tuple[tuple[float, float], ...]


def normalizar(nombre: str) -> str:
    """Nombre del ambiente como clave: sin tildes, en minúsculas y con espacios simples ("  Baño " -> "bano")."""
    sin_tildes = "".join(c for c in unicodedata.normalize("NFKD", nombre) if not unicodedata.combining(c))
    return " ".join(sin_tildes.lower().split())


def cargar_ambientes(escenario: str) -> dict[str, Ambiente]:
    with open(RAIZ / "escenarios" / escenario / "ambientes.yaml", encoding="utf-8") as f:
        crudo = yaml.safe_load(f)
    return {
        normalizar(nombre): Ambiente(tuple(a["prefijos"]), tuple((float(x), float(y)) for x, y in a["puntos"]))
        for nombre, a in crudo.items()
    }


def cargar_nav():
    """launch_g1_nav.py vive en la raíz del repo; se importa recién cuando hace falta la física."""
    if str(RAIZ) not in sys.path:
        sys.path.insert(0, str(RAIZ))
    import launch_g1_nav
    return launch_g1_nav


def construir_modelo(escenario: str):
    nav = cargar_nav()
    nav.SCENARIO = escenario  # build_model lee el escenario de esta global del script
    return nav.build_model()


class Simulacion:
    """La física del G1 en un escenario. `paso()` avanza un ciclo de control y corre en el hilo de la simulación;
    `modo`, `inspeccionar`, `reiniciar` e `incidente` se llaman desde el servidor y solo tocan el estado compartido
    bajo `_lock`."""

    def __init__(self, escenario: str, tiempo_real: bool = True):
        import mujoco
        import numpy as np
        import onnxruntime as ort

        self._mj, self._np, self._nav = mujoco, np, cargar_nav()
        nav = self._nav
        cfg = nav.load_yaml(nav.DEPLOY_YAML_PATH)
        accion = cfg["actions"]["JointPositionAction"]
        self._default_q = np.array(cfg["default_joint_pos"], dtype=np.float64)
        self._escala, self._offset = np.array(accion["scale"]), np.array(accion["offset"])
        self._rangos = cfg["commands"]["base_velocity"]["ranges"]
        self._params = cfg["observations"]["navigation_velocity_commands"]["params"]
        self._periodo = cfg["observations"]["navigation_gait_phase"]["params"]["period"]
        self.control_dt = cfg["step_dt"]
        nav_cfg = nav.load_yaml(nav.NAV_CONFIG_PATH)
        self._llegada, self._pausa = nav_cfg["arrival_radius"], nav_cfg["pause_duration"]
        self._alcanzado = self._llegada + MARGEN_LLEGADA  # distancia a la que un punto (o P) cuenta como alcanzado

        self.model, self.data = construir_modelo(escenario)
        self._addr = nav.resolve_joint_addresses(self.model)
        nav.apply_pd_gains(self.model, self._addr, np.array(cfg["stiffness"]), np.array(cfg["damping"]))
        self._propios = nav.geoms_del_robot(self.model)
        self._cuerpo_de_geom = [self.model.body(int(b)).name for b in self.model.geom_bodyid]
        self._decimacion = round(self.control_dt / self.model.opt.timestep)
        self._sesion = ort.InferenceSession(nav.POLICY_ONNX_PATH, providers=["CPUExecutionProvider"])
        self._entrada = self._sesion.get_inputs()[0].name
        self._salida = self._sesion.get_outputs()[0].name
        celdas = round(nav.GRILLA_M / nav.RES)
        self._L = np.zeros((celdas, celdas))
        self._lo = np.array(INICIO) - nav.GRILLA_M / 2
        self._tiempo_real = tiempo_real

        self._lock = threading.Lock()
        self._modo = "quieto"
        self._clave: Optional[str] = None
        self._pendientes: list[tuple[float, float]] = []
        self._total = 1
        self._vistos: set[str] = set()
        self._prefijos: tuple[str, ...] = ()
        self._bloqueo = False
        self._pedido_reinicio = False
        self._en_inicio = True
        self._detenida = False  # el hilo de la física terminó: no hay robot hasta reiniciar el servidor
        self.caido = False
        self._reiniciar_fisica()

    # --- API para el servidor (otro hilo) ---

    def modo(self, modo: str) -> None:
        """"inspeccionar" (ir a los puntos pendientes), "regresar" (ir a P) o "quieto" (parado en el lugar)."""
        with self._lock:
            self._modo = modo

    def inspeccionar(self, clave: str, ambiente: Ambiente) -> tuple[float, list[str]]:
        """Fija el ambiente a recorrer (si cambió la clave) y devuelve (cobertura, obstáculos vistos)."""
        with self._lock:
            if clave != self._clave:
                self._clave, self._prefijos = clave, ambiente.prefijos
                self._pendientes, self._total = list(ambiente.puntos), len(ambiente.puntos)
                self._vistos = set()
            return 1.0 - len(self._pendientes) / self._total, sorted(self._vistos)

    def reiniciar(self) -> None:
        """Recuperación presencial: el robot vuelve parado a P en el próximo paso."""
        with self._lock:
            self._pedido_reinicio = True
            self.caido = False

    def incidente(self) -> Optional[Incident]:
        with self._lock:
            if self.caido or self._detenida:
                return Incident.Fall
            if self._bloqueo:
                self._bloqueo = False
                return Incident.Blocked
            return None

    def llego_a_inicio(self) -> bool:
        with self._lock:
            return self._en_inicio

    def iniciar(self, visor: bool = False) -> None:
        threading.Thread(target=self._bucle, args=(visor,), daemon=True, name="g1-mujoco").start()

    # --- hilo de la simulación ---

    def _bucle(self, visor: bool) -> None:
        try:
            if visor:
                import mujoco.viewer
                with mujoco.viewer.launch_passive(self.model, self.data, show_left_ui=False, show_right_ui=False) as v:
                    with v.lock():  # vista de planta oblicua de todo el departamento
                        v.cam.lookat[:] = (2.7, 0.3, 0.0)
                        v.cam.distance, v.cam.elevation, v.cam.azimuth = 11.0, -62.0, 90.0
                    while v.is_running():
                        self._paso_a_tiempo(v.sync)
                log.warning("Se cerró el visor de MuJoCo: la simulación del G1 se detuvo.")
            else:
                while True:
                    self._paso_a_tiempo(None)
        except Exception:
            log.exception("La simulación del G1 se detuvo por un error.")
        finally:
            # Sin física no hay robot: se informa como falla (el dominio aborta y alerta), nunca en silencio.
            with self._lock:
                self._detenida = True

    def _paso_a_tiempo(self, sincronizar_visor) -> None:
        inicio = time.perf_counter()
        self.paso()
        if sincronizar_visor:
            sincronizar_visor()
        if self._tiempo_real:
            time.sleep(max(0.0, self.control_dt - (time.perf_counter() - inicio)))

    def paso(self) -> None:
        nav = self._nav
        if self._pedido_reinicio:
            self._reiniciar_fisica()
        pos, quat = nav.get_base_pose(self.data, self._addr)
        with self._lock:
            self._en_inicio = math.dist(pos[:2], INICIO) <= self._alcanzado
        if self._n % nav.RAYOS_CADA == 0:
            self._mirar(pos)
        meta = self._meta(pos)
        cmd = self._comando(pos, quat, meta)
        self._actuar(quat, cmd)
        self._vigilar_caida(pos, quat)
        self._n += 1

    def _reiniciar_fisica(self) -> None:
        np = self._np
        self._nav.init_state(self.model, self.data, self._addr, self._default_q)
        self._estado_nav = {"current_idx": 0, "waiting_at_waypoint": False, "arrived_time": 0.0,
                            "smoothed_cmd": np.zeros(3), "solo_pausa_final": True}
        self._fase = {"global_phase": 0.0}
        self._ultima_accion = np.zeros(len(self._nav.JOINT_NAMES))
        self._n = 0
        self._meta_actual: Optional[tuple[float, float]] = None
        self._waypoints: list = []
        self._mejor_dist = math.inf
        self._desde = self.data.time
        with self._lock:
            self._pedido_reinicio = False

    def _meta(self, pos) -> Optional[tuple[float, float]]:
        """Punto al que hay que ir ahora; marca como alcanzado el punto pendiente si el robot ya llegó."""
        with self._lock:
            if self.caido or self._modo == "quieto":
                return None
            if self._modo == "regresar":
                return None if math.dist(pos[:2], INICIO) <= self._alcanzado else INICIO
            while self._pendientes and math.dist(pos[:2], self._pendientes[0]) <= self._alcanzado:
                self._pendientes.pop(0)
            return self._pendientes[0] if self._pendientes else None

    def _comando(self, pos, quat, meta):
        nav, np = self._nav, self._np
        if meta is None:
            self._meta_actual = None
            self._estado_nav["smoothed_cmd"] = np.zeros(3)
            return np.zeros(3)
        if meta != self._meta_actual:  # punto nuevo o reanudación tras estar quieto: replanificar y vigilar de cero
            self._meta_actual, self._waypoints = meta, []
            self._mejor_dist, self._desde = math.inf, self.data.time
        if not self._waypoints or self._n % nav.REPLAN_CADA == 0:
            self._waypoints = nav.planificar_en_vivo(self._L, self._lo, pos, meta) or [list(meta)]
            self._estado_nav["current_idx"] = 0
            self._estado_nav["waiting_at_waypoint"] = False
        cmd, _, _ = nav.nav_velocity_command(pos, quat, self._waypoints, self._estado_nav, self._params,
                                             self._rangos, self._llegada, self._pausa, self.data.time)
        distancia = math.dist(pos[:2], meta)
        if distancia < self._mejor_dist - AVANCE_MINIMO:
            self._mejor_dist, self._desde = distancia, self.data.time
        elif self.data.time - self._desde > BLOQUEO_S:
            self._desde = self.data.time
            with self._lock:
                self._bloqueo = True
        return cmd

    def _actuar(self, quat, cmd) -> None:
        nav, data, addr = self._nav, self.data, self._addr
        fase = nav.navigation_gait_phase(self._periodo, self.control_dt, self._fase, cmd)
        obs = nav.build_observation(data, addr, quat, data.qpos[addr["qpos_adr"]], data.qvel[addr["dof_adr"]],
                                    self._default_q, cmd, fase, self._ultima_accion)
        accion = self._sesion.run([self._salida], {self._entrada: obs})[0].reshape(-1)
        data.ctrl[addr["actuator_ids"]] = accion * self._escala + self._offset
        self._ultima_accion = accion
        for _ in range(self._decimacion):
            self._mj.mj_step(self.model, data)

    def _vigilar_caida(self, pos, quat) -> None:
        if self._nav.get_projected_gravity(quat)[2] > -0.3 or pos[2] < ALTURA_CAIDO:
            with self._lock:
                if not self._pedido_reinicio:
                    self.caido = True

    def _mirar(self, pos) -> None:
        """Barrido del LiDAR en cada altura: actualiza el mapa de ocupación y anota los muebles cercanos del ambiente."""
        cercanos = set()
        for altura in ALTURAS_LIDAR:
            angulos, dist, golpes = self._rayos(pos, altura)
            self._nav.actualizar_mapa(self._L, self._lo, pos, angulos, dist)
            cercanos.update(self._cuerpo_de_geom[g] for g, d in zip(golpes, dist) if g >= 0 and d <= RADIO_OBSTACULO)
        with self._lock:
            if self._modo == "inspeccionar":
                self._vistos.update(c for c in cercanos if c.startswith(self._prefijos))

    def _rayos(self, pos, altura):
        """Como medir_rayos de launch_g1_nav.py, pero devuelve también qué geom tocó cada rayo (-1 si ninguno)."""
        np, nav, mj = self._np, self._nav, self._mj
        angulos = np.linspace(-math.pi, math.pi, nav.RAYOS, endpoint=False)
        dist = np.full(nav.RAYOS, nav.RAYOS_ALCANCE)
        golpes = np.full(nav.RAYOS, -1)
        geomid = np.zeros(1, dtype=np.int32)
        for i, a in enumerate(angulos):
            vec = np.array([math.cos(a), math.sin(a), 0.0])
            pnt = np.array([pos[0], pos[1], altura])
            recorrido = 0.0
            while recorrido < nav.RAYOS_ALCANCE:
                d = mj.mj_ray(self.model, self.data, pnt, vec, None, 1, -1, geomid)
                if d < 0:
                    break
                if geomid[0] not in self._propios:
                    dist[i], golpes[i] = min(nav.RAYOS_ALCANCE, recorrido + d), geomid[0]
                    break
                pnt = pnt + vec * (d + 0.01)
                recorrido += d + 0.01
        return angulos, dist, golpes


class MuJoCoRobot:
    """RobotAdapter sobre `Simulacion`. Traduce el estado del dominio a modos del robot y lo observado a `Advance`."""

    def __init__(self, escenario: str, visor: bool = False, sim: Optional[Simulacion] = None):
        if escenario not in ESCENARIOS:
            raise ValueError(f"Escenario desconocido: {escenario!r}. Opciones: {', '.join(ESCENARIOS)}")
        self.name = f"mujoco:{escenario}"
        self._ambientes = cargar_ambientes(escenario)
        self._sin_mapear: set[str] = set()
        self._incidente: Optional[Incident] = None
        self._estado_previo = RobotState.Ready
        self._pasos = 0
        self._sim = sim or Simulacion(escenario)
        if sim is None:
            self._sim.iniciar(visor)

    def advance(self, state: DomainState, mission: Mission) -> Advance:
        nombre = mission.property.route[mission.index]
        actual = mission.rooms[nombre]
        self._pasos += 1
        descarga = self._pasos % DESCARGA_CADA == 0 and state.battery > 21
        battery = state.battery - 1 if descarga else state.battery
        ambiente = self._ambientes.get(normalizar(nombre))
        if ambiente is None:
            # El robot no tiene cómo llegar a un ambiente que el escenario no tiene: nunca se informa como recorrido.
            # Se traba cada vez que se intenta (también tras reanudar): la salida es volver a P o cancelar.
            self._incidente = Incident.Blocked
            if nombre not in self._sin_mapear:
                self._sin_mapear.add(nombre)
                log.warning("El ambiente %r no existe en el escenario: se informa paso bloqueado.", nombre)
            return Advance(coverage=actual.coverage, object_ids=list(actual.ids), battery=battery)
        cobertura, vistos = self._sim.inspeccionar(f"{mission.id}/{nombre}", ambiente)
        return Advance(coverage=cobertura, object_ids=list(dict.fromkeys([*actual.ids, *vistos])), battery=battery)

    def sync(self, state: DomainState) -> None:
        recuperado = state.robot == RobotState.Ready and self._estado_previo in (RobotState.Stopped, RobotState.Fallen)
        if state.robot == RobotState.Ready and (self._sim.caido or recuperado):
            self._sim.reiniciar()  # recuperación presencial: el operador deja el robot parado en P
        self._estado_previo = state.robot
        live = domain.active_mission(state)
        if state.robot in (RobotState.Stopped, RobotState.Fallen) or not state.link:
            modo = "quieto"  # sin enlace el movimiento no es verificable: el robot se detiene por seguridad
        elif live is None:
            modo = "quieto"  # sin inspección activa el robot no se mueve por su cuenta (requiere acción nueva)
        elif live.status == MissionStatus.Returning:
            modo = "regresar"
        elif live.status == MissionStatus.Running and state.movement:
            modo = "inspeccionar"
        else:
            modo = "quieto"  # pausada, trabada o esperando que se confirme la orden
        self._sim.modo(modo)

    def incident(self) -> Optional[Incident]:
        if self._incidente is not None:
            incidente, self._incidente = self._incidente, None
            return incidente
        return self._sim.incidente()

    def returned(self, state: DomainState) -> bool:
        return self._sim.llego_a_inicio() and not self._sim.caido
