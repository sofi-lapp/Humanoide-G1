"""API de Habitat Inspection.

REST:
  GET  /api/health                       estado del servicio y del adaptador de robot
  GET  /api/state                        instantánea completa (incluye `operator`: quién tiene el robot, o null)
  POST /api/session                      abrir la sesión del operador {operator, deviceId, code?} -> {token, operator}
  DELETE /api/session                    liberarla (header X-Habitat-Session)
  POST /api/actions                      enviar una intención; exige el header X-Habitat-Session del operador
  GET  /api/missions/{id}/report         informe por ambiente y resultado
  GET  /api/missions/{id}/log            registro horario de la inspección
WebSocket:
  /ws/telemetry[?session=<token>]        instantánea cada 500 ms (la respuesta de POST /api/actions trae la del momento)

Operador único: un solo dispositivo manda órdenes; los demás pueden mirar (lecturas y WebSocket abiertos). La sesión
es del dispositivo (`deviceId` aleatorio que la app genera una vez): solo ese mismo teléfono la reabre. Otro dispositivo,
aunque use el mismo nombre, recién puede tomar el robot si la sesión se liberó o no dio señales por SESSION_TTL_MS.

Variables de entorno (ver README.md):
  HABITAT_DB             ruta del SQLite (por defecto backend/data/habitat.db)
  HABITAT_SIM_ENDPOINTS  1 habilita las acciones del «Simulador de pruebas» (apagadas por defecto)
  HABITAT_CORS_ORIGINS   orígenes web permitidos, separados por coma (por defecto ninguno: la app Android no lo necesita)
  HABITAT_ANNOUNCE       0 deja de anunciar el backend en la red local (mDNS `_habitat._tcp`); HABITAT_PORT = puerto anunciado
  HABITAT_ROBOT          mujoco para usar el G1 del simulador (con HABITAT_ESCENARIO y HABITAT_VISOR=1)
  HABITAT_PAIRING_CODE   si está definido, abrir la sesión exige este código de emparejamiento
"""
from __future__ import annotations

import asyncio
import contextlib
import dataclasses
import logging
import os
import secrets
from typing import Any

from fastapi import FastAPI, Header, HTTPException, Response, WebSocket, WebSocketDisconnect
from fastapi.middleware.cors import CORSMiddleware

from . import domain
from .models import (
    Command, DomainState, MissionStatus, OperatorSession, RobotState, Scenario, args_from_json, now_ms,
    property_from_json, to_json,
)
from .robot import Incident, RobotAdapter, SimulatedRobot
from .seed import demo_state
from .store import Store

TICK_S = 0.5
SAVE_EVERY_S = 5.0
MAX_EVENTS = 2_000
CLIENT_TIMEOUT_MS = 10_000  # sin la app del operador por este tiempo, el enlace se da por perdido
SESSION_TTL_MS = 60_000  # sin señales del operador por este tiempo, otra persona puede tomar el robot
SESSION_HEADER = "X-Habitat-Session"
NO_SESSION = "Sesión de operador requerida: conectate desde la app."
NO_DEVICE = "Falta el identificador de este dispositivo: actualizá la app."

log = logging.getLogger(__name__)


class Runtime:
    """Dueño del estado. Todas las mutaciones pasan por `dispatch`, bajo un lock."""

    def __init__(self, store: Store, robot: RobotAdapter, allow_test_actions: bool = True):
        self.store = store
        self.robot = robot
        self.allow_test_actions = allow_test_actions
        self.lock = asyncio.Lock()
        self.dirty = False
        # Watchdog del operador: el enlace no es solo el del robot, también el de la app que lo supervisa.
        self.last_client_ms = now_ms()
        self.ws_clients = 0  # solo los WebSocket del operador: quien mira no lo mantiene vivo
        self.watchdog_tripped = False
        self.session: OperatorSession | None = None
        self.pairing_code = os.environ.get("HABITAT_PAIRING_CODE") or None
        loaded = store.load()
        if loaded is None:
            self.state = demo_state()
        else:
            self.state = loaded
            self._recover_after_restart()
        # El plano lo define el robot conectado, no lo guardado: si cambia el escenario, cambian los ambientes.
        self.state.available_rooms = robot.available_rooms()
        self.store.save(self.state)

    def _recover_after_restart(self) -> None:
        """Si el servidor se reinició con una inspección viva, no hay garantía sobre el robot: se aborta."""
        now = now_ms()
        self.state.last_update_ms = now
        self.state.next_step_ms = now + 1000
        self.state.movement = False
        self.state.link = True
        am = domain.active_mission(self.state)
        if am is not None:
            am.status = MissionStatus.Aborted
            am.ended_at_ms = now
            self.state.robot = RobotState.Stopped
            self.state.checks = False
            self.state.sequence += 1
            self.state.events.append(
                domain.InspectionEvent(f"e-{self.state.sequence}", now, "Inspección abortada: el servidor se reinició.", am.id))
        for o in self.state.orders:
            if o.status.name == "Pending":
                o.status = domain.OrderStatus.NoResponse
                o.reason = "El servidor se reinició; no se reenvía"

    def snapshot(self) -> dict[str, Any]:
        return {"serverNowMs": now_ms(), "robotAdapter": self.robot.name, "testActions": self.allow_test_actions,
                "operator": self.session.operator if self.session else None, "state": to_json(self.state)}

    def _session_alive(self, now: int) -> bool:
        return self.session is not None and now - self.session.last_seen_ms < SESSION_TTL_MS

    def _taken_by(self) -> HTTPException:
        return HTTPException(409, f"El robot lo está operando {self.session.operator} desde otro dispositivo.")

    def open_session(self, operator: Any, code: Any = None, device_id: Any = None) -> OperatorSession:
        name = operator.strip() if isinstance(operator, str) else ""
        if not 2 <= len(name) <= 40:
            raise HTTPException(422, "El nombre del operador tiene que tener entre 2 y 40 caracteres.")
        if not (isinstance(device_id, str) and 8 <= len(device_id) <= 128):
            raise HTTPException(422, NO_DEVICE)
        if self.pairing_code and not (isinstance(code, str) and secrets.compare_digest(code, self.pairing_code)):
            raise HTTPException(401, "Código de emparejamiento incorrecto.")
        now = now_ms()
        # Solo el mismo dispositivo (la app reiniciada en ese teléfono) reemplaza una sesión viva; el nombre es público
        # y no prueba nada. Cualquier otro espera a que se libere o venza el TTL.
        if self._session_alive(now) and not secrets.compare_digest(self.session.device_id.encode(), device_id.encode()):
            raise self._taken_by()
        self.session = OperatorSession(secrets.token_urlsafe(24), name, now, device_id)
        log.info("Sesión de operador abierta: %s", name)
        return self.session

    def is_operator(self, token: str | None) -> bool:
        return bool(token) and self.session is not None and secrets.compare_digest(token, self.session.token)

    def require_operator(self, token: str | None) -> None:
        if self.is_operator(token):
            return
        if token and self._session_alive(now_ms()):
            raise self._taken_by()  # su sesión venció o la reemplazó otro dispositivo
        raise HTTPException(401, NO_SESSION)

    def close_session(self, token: str | None) -> None:
        if not self.is_operator(token):
            raise HTTPException(401, NO_SESSION)
        log.info("Sesión de operador cerrada: %s", self.session.operator)
        self.session = None

    def client_seen(self) -> None:
        """La app del operador dio señales de vida. Si el watchdog había cortado el enlace, se reconecta (el dominio
        reconcilia y deja la inspección en pausa: nada se mueve sin una orden nueva)."""
        self.last_client_ms = now_ms()
        if self.session is not None:
            self.session.last_seen_ms = self.last_client_ms
        if self.watchdog_tripped and not self.state.link:
            self.state = domain.transition(self.state, domain.SetNetwork(True), now_ms(), self.robot)
            self.robot.sync(self.state)
            log.info("La app del operador volvió: enlace restablecido.")
        self.watchdog_tripped = False

    def _watchdog(self, now: int) -> None:
        if (self.watchdog_tripped or self.ws_clients > 0 or not self.state.link
                or domain.active_mission(self.state) is None or now - self.last_client_ms < CLIENT_TIMEOUT_MS):
            return
        # Nadie supervisa: se trata como enlace perdido (el robot se queda quieto y queda la alerta).
        self.state = domain.transition(self.state, domain.SetNetwork(False), now, self.robot)
        self.watchdog_tripped = True
        log.warning("Sin la app del operador por %d s: enlace dado por perdido.", CLIENT_TIMEOUT_MS // 1000)

    async def dispatch(self, action: Any) -> dict[str, Any]:
        if isinstance(action, domain.SendCommand):
            # La orden lleva el operador de la sesión, no el que diga el cuerpo: así C01 registra quién inspeccionó.
            operator = self.session.operator if self.session else None
            action = domain.SendCommand(action.command, dataclasses.replace(action.args, operator=operator))
        async with self.lock:
            reason = domain.rejection_reason(self.state, action, now_ms())
            if reason:
                raise HTTPException(409, reason)
            self.state = domain.transition(self.state, action, now_ms(), self.robot)
            self.robot.sync(self.state)
            self.dirty = True
            self.store.save(self.state)
            self.dirty = False
            return self.snapshot()

    async def tick(self) -> None:
        async with self.lock:
            now = now_ms()
            self.state = domain.transition(self.state, domain.Tick(), now, self.robot)
            self.state = self._apply_incident(self.state, now)
            self._watchdog(now)
            if len(self.state.events) > MAX_EVENTS:
                self.state.events = self.state.events[-MAX_EVENTS:]
            self.dirty = True
            self.robot.sync(self.state)

    def _apply_incident(self, state: DomainState, now: int) -> DomainState:
        """Lo que el robot detecta físicamente entra al dominio como las mismas acciones que prueba el simulador."""
        incident = self.robot.incident()
        if incident == Incident.Fall and state.robot != RobotState.Fallen:
            return domain.transition(state, domain.SimulateFall(), now, self.robot)
        if incident == Incident.Blocked:
            return domain.transition(state, domain.BlockPath(), now, self.robot)
        return state

    async def run(self) -> None:
        since_save = 0.0
        while True:
            await asyncio.sleep(TICK_S)
            try:
                await self.tick()
                since_save += TICK_S
                if self.dirty and since_save >= SAVE_EVERY_S:
                    async with self.lock:
                        self.store.save(self.state)
                        self.dirty = False
                    since_save = 0.0
            except Exception:
                # Un error en un tick no puede apagar el servidor en silencio: se registra y se sigue.
                log.exception("Falló un tick del servidor; se reintenta en el próximo.")


def parse_action(body: dict[str, Any], allow_test_actions: bool) -> Any:
    kind = body.get("type")
    try:
        if kind == "SendCommand":
            return domain.SendCommand(Command[body["command"]], args_from_json(body.get("args")))
        if kind == "SetChecks":
            if type(body.get("value")) is not bool:
                raise HTTPException(422, "value debe ser booleano.")
            property_id = body.get("propertyId")
            if property_id is not None and not isinstance(property_id, str):
                raise HTTPException(422, "propertyId debe ser texto.")
            return domain.SetChecks(body["value"], property_id)
        if kind == "SetScenario":
            return domain.SetScenario(Scenario[body["value"]])
        if kind == "SaveProperty":
            return domain.SaveProperty(property_from_json(body["property"]))
        if kind == "Recover":
            return domain.Recover(bool(body.get("presence", False)))
        if kind == "ClearPath":
            presence = body.get("presence", False)
            if not isinstance(presence, bool):
                raise TypeError("presence tiene que ser un booleano.")
            return domain.ClearPath(presence)
        test_actions = {
            "SetNetwork": lambda: domain.SetNetwork(bool(body["online"])),
            "SetBattery": lambda: domain.SetBattery(int(body["value"])),
            "SimulateFall": domain.SimulateFall,
            "BlockPath": domain.BlockPath,
            "ResolveCause": domain.ResolveCause,
            "SetTimeRatio": lambda: domain.SetTimeRatio(float(body["value"])),
            "RequestStabilization": domain.RequestStabilization,
            "RejectNext": domain.RejectNext,
        }
        if kind in test_actions:
            if not allow_test_actions:
                raise HTTPException(403, "Las acciones del simulador de pruebas están deshabilitadas.")
            return test_actions[kind]()
    except (KeyError, ValueError, TypeError) as exc:
        raise HTTPException(422, f"Acción inválida: {exc!r}") from exc
    raise HTTPException(422, f"Tipo de acción desconocido: {kind!r}")


def robot_from_env() -> RobotAdapter:
    if os.environ.get("HABITAT_ROBOT", "simulado") == "mujoco":
        from .mujoco_robot import MuJoCoRobot  # importa mujoco solo si se pide
        return MuJoCoRobot(os.environ.get("HABITAT_ESCENARIO", "depto_2_ambientes"),
                           visor=os.environ.get("HABITAT_VISOR") == "1")
    return SimulatedRobot()


def create_app(db_path: str | None = None, robot: RobotAdapter | None = None,
               run_loop: bool = True, allow_test_actions: bool | None = None) -> FastAPI:
    db_path = db_path or os.environ.get("HABITAT_DB", os.path.join(os.path.dirname(__file__), "..", "data", "habitat.db"))
    if allow_test_actions is None:
        allow_test_actions = os.environ.get("HABITAT_SIM_ENDPOINTS", "0") == "1"  # seguras por defecto
    runtime = Runtime(Store(db_path), robot or robot_from_env(), allow_test_actions)

    @contextlib.asynccontextmanager
    async def lifespan(_: FastAPI):
        task = asyncio.create_task(runtime.run()) if run_loop else None
        announcer = None
        if os.environ.get("HABITAT_ANNOUNCE", "1") != "0":
            from .announce import Announcer
            announcer = Announcer(int(os.environ.get("HABITAT_PORT", "8000")), runtime.robot.name)
            # zeroconf es bloqueante: se registra fuera del event loop
            await asyncio.to_thread(announcer.start)
        yield
        if announcer:
            await asyncio.to_thread(announcer.stop)
        if task:
            task.cancel()
        runtime.store.save(runtime.state)

    app = FastAPI(title="Habitat Inspection API", version="0.1.0", lifespan=lifespan)
    origins = [o.strip() for o in os.environ.get("HABITAT_CORS_ORIGINS", "").split(",") if o.strip()]
    if origins:  # solo para clientes web; la app Android no pasa por CORS
        app.add_middleware(CORSMiddleware, allow_origins=origins, allow_methods=["GET", "POST", "DELETE"],
                           allow_headers=["Content-Type", SESSION_HEADER])
    app.state.runtime = runtime

    @app.get("/api/health")
    async def health():
        return {"ok": True, "robotAdapter": runtime.robot.name, "testActions": runtime.allow_test_actions}

    @app.get("/api/state")
    async def get_state():
        return runtime.snapshot()

    @app.post("/api/session")
    async def open_session(body: dict[str, Any]):
        async with runtime.lock:
            s = runtime.open_session(body.get("operator"), body.get("code"), body.get("deviceId"))
        return {"token": s.token, "operator": s.operator}

    @app.delete("/api/session", status_code=204)
    async def close_session(x_habitat_session: str | None = Header(None)):
        async with runtime.lock:
            runtime.close_session(x_habitat_session)
        return Response(status_code=204)

    @app.post("/api/actions")
    async def post_action(body: dict[str, Any], x_habitat_session: str | None = Header(None)):
        runtime.require_operator(x_habitat_session)
        # Señal de vida del operador: sus órdenes (y su WebSocket, más abajo). Una lectura no cuenta: un curl, un
        # monitoreo o el sondeo de descubrimiento mantendrían "vivo" a un operador que ya no está.
        runtime.client_seen()
        return await runtime.dispatch(parse_action(body, runtime.allow_test_actions))

    def _mission(mission_id: str):
        m = next((m for m in runtime.state.missions if m.id == mission_id), None)
        if m is None:
            raise HTTPException(404, "Inspección inexistente.")
        return m

    @app.get("/api/missions/{mission_id}/report")
    async def report(mission_id: str):
        return domain.compute_report(_mission(mission_id))

    @app.get("/api/missions/{mission_id}/log")
    async def log(mission_id: str):
        return domain.mission_log(runtime.state, _mission(mission_id))

    @app.websocket("/ws/telemetry")
    async def telemetry(ws: WebSocket):
        await ws.accept()
        token = ws.query_params.get("session")
        counted = False  # solo el WebSocket del operador cuenta como presencia; el resto solo mira
        try:
            while True:
                if runtime.is_operator(token) != counted:  # su sesión pudo cerrarse o reemplazarse
                    counted = not counted
                    runtime.ws_clients += 1 if counted else -1
                if counted:
                    runtime.client_seen()
                await ws.send_json(runtime.snapshot())
                if counted:
                    runtime.client_seen()  # el envío no falló: la app sigue conectada
                await asyncio.sleep(TICK_S)
        except (WebSocketDisconnect, RuntimeError):
            return
        finally:
            if counted:
                runtime.ws_clients -= 1
                runtime.last_client_ms = now_ms()  # el plazo del watchdog corre desde que se fue

    return app


app = create_app()
