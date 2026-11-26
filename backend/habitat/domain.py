"""Reglas de la inspección (portadas de `HabitatDomain.kt`): habilitación de comandos, estados de misión y
orden, alertas, conteo de obstáculos e informe. Es la única fuente de verdad: la app solo muestra el estado
y envía intenciones; este módulo decide.

`transition` es pura respecto de su entrada: trabaja sobre una copia y devuelve el estado nuevo.
"""
from __future__ import annotations

import copy
import math
import unicodedata
from dataclasses import dataclass, field
from typing import Any, Optional

from .models import (
    AlertItem, AlertKind, AlertSeverity, Command, CommandArgs, DomainOrder, DomainState, InspectionEvent,
    Mission, MissionStatus, OrderStatus, Property, RobotState, RoomResult, Scenario,
)
from .robot import RobotAdapter, SimulatedRobot

STALE_AFTER_S = 3.0
DISCONNECTED_AFTER_S = 10.0
ORDER_TIMEOUT_MS = 5000
ORDER_DECISION_MS = 1000
UNFAVORABLE_OBSTACLES = 6  # obstáculos únicos en UN ambiente para que sea desfavorable
_UNSET: Any = object()
# Alertas cuya causa no se resuelve en el lugar (batería, enlace): «Resolver causa» no las apaga.
_CAUSE_OUTSIDE_SITE = (AlertKind.BATTERY_LOW, AlertKind.BATTERY_CRITICAL, AlertKind.LINK_LOST)


# ---------- consultas ----------

def active_mission(state: DomainState) -> Optional[Mission]:
    return next((m for m in state.missions if not m.status.is_terminal), None)


def freshness(state: DomainState, now_ms: int) -> str:
    age = (now_ms - state.last_update_ms) / 1000.0
    if age >= DISCONNECTED_AFTER_S:
        return "Disconnected"
    if age >= STALE_AFTER_S:
        return "Stale"
    return "Recent"


def normalize_room(name: str) -> str:
    """Nombre de ambiente comparable: sin tildes, en minúsculas y con espacios simples ("  Baño " -> "bano")."""
    sin_tildes = "".join(c for c in unicodedata.normalize("NFKD", name) if not unicodedata.combining(c))
    return " ".join(sin_tildes.lower().split())


def missing_rooms(state: DomainState, p: Property) -> list[str]:
    """Ambientes del recorrido que no existen en el plano cargado (vacío si no hay plano)."""
    if state.available_rooms is None:
        return []
    known = {normalize_room(r) for r in state.available_rooms}
    return [r for r in p.route if normalize_room(r) not in known]


SUPPORTED_ROOMS = ["Living", "Cocina", "Dormitorio", "Baño", "Comedor", "Escritorio", "Lavadero", "Balcón", "Pasillo", "Vestidor", "Hall", "Patio", "Acceso", "Entrepiso"]


def property_save_reason(state: DomainState, p: Property) -> str:
    invalid = validate_property(p)
    if invalid:
        return invalid
    known = {normalize_room(r) for r in (state.available_rooms if state.available_rooms is not None else SUPPORTED_ROOMS)}
    if any(normalize_room(r) not in known for r in p.rooms):
        return "Elegí ambientes disponibles en el plano."
    return ""


def validate_property(p: Property) -> str:
    name = p.name.strip()
    if not p.id.strip() or len(name) < 3 or len(name) > 60:
        return "Nombre obligatorio de 3–60 caracteres."
    address = p.address.strip()
    if len(address) < 5 or len(address) > 120:
        return "Dirección obligatoria de 5–120 caracteres."
    names = [normalize_room(r) for r in p.rooms]
    if not names or len(names) > 10 or any((not n) or len(n) > 60 for n in names) or len(set(names)) != len(names):
        return "Debe haber 1–10 ambientes con nombres únicos (hasta 60 caracteres)."
    if len(p.route) != len(p.rooms) or len(set(p.route)) != len(p.rooms) or any(r not in p.rooms for r in p.route):
        return "El recorrido debe incluir cada ambiente exactamente una vez."
    return ""


def room_verdict(room: RoomResult) -> str:
    if len(set(room.ids)) >= UNFAVORABLE_OBSTACLES:
        return "desfavorable"
    if room.blocked:
        return "intervención por paso bloqueado"
    if room.coverage == 0.0:
        return "no evaluado"
    if room.coverage < 1.0:
        return "evaluación parcial"
    return "dentro del umbral"


def compute_report(mission: Mission) -> dict[str, Any]:
    items = []
    for name, room in mission.rooms.items():
        unique = list(dict.fromkeys(room.ids))
        items.append({
            "name": name, "uniqueIds": unique, "coverage": room.coverage,
            "blocked": room.blocked, "verdict": room_verdict(room),
        })
    # Redondeo hacia arriba en .5 (como `roundToInt` de la app): `round()` redondea al par y 12,5 % quedaba en 12.
    progress = 0 if not items else math.floor(sum(i["coverage"] for i in items) / len(items) * 100 + 0.5)
    if any(len(i["uniqueIds"]) >= UNFAVORABLE_OBSTACLES for i in items):
        verdict = "desfavorable"
    elif any(i["blocked"] for i in items):
        verdict = "requiere intervención"
    elif (mission.status != MissionStatus.Completed or not items
          or set(mission.rooms) != set(mission.property.rooms)
          or any(i["coverage"] != 1.0 for i in items)):
        verdict = "sin dictamen global: evaluación pendiente"
    else:
        verdict = "dentro del umbral"
    return {
        "operator": mission.operator,
        "rooms": items, "progress": progress,
        "totalObstacles": sum(len(i["uniqueIds"]) for i in items),
        "verdict": verdict,
        "favorable": verdict == "dentro del umbral",
    }


def mission_log(state: DomainState, mission: Mission) -> list[dict[str, Any]]:
    lines = []
    for o in state.orders:
        if o.mission_id != mission.id:
            continue
        suffix = f" ({o.reason})" if o.reason else ""
        lines.append({"atMs": o.created_at_ms, "text": f"Orden enviada: {o.command.label} → {o.status.label}{suffix}"})
    import re
    order_event = re.compile(r"^o-\d+:")
    for e in state.events:
        if e.mission_id == mission.id and not order_event.search(e.text):
            lines.append({"atMs": e.at_ms, "text": e.text})
    return sorted(lines, key=lambda l: l["atMs"])


def disabled_reason(state: DomainState, command: Command, now_ms: int, args: Optional[CommandArgs] = None) -> str:
    """Motivo por el que el comando no puede enviarse ahora; cadena vacía si está habilitado."""
    args = args or CommandArgs()
    active = active_mission(state)

    if command == Command.C07:
        alert = next((a for a in state.alerts if a.id == args.alert_id), None)
        if alert is None:
            return "Seleccioná una alerta existente."
        if alert.acknowledged:
            return "Alerta ya reconocida; la causa puede seguir activa."
        if alert.severity == AlertSeverity.Critical and not args.presence:
            return "Requiere comprobación presencial explícita."
        return ""

    if not state.link or freshness(state, now_ms) != "Recent":
        if command == Command.C06:
            return "Sin garantía de detención: sin enlace reciente. Acudí al lugar y usá medios físicos."
        return "Requiere enlace y telemetría reciente."
    # La detención nunca espera a otra orden: es la salida ante un riesgo (material de robótica: detener siempre).
    if command != Command.C06 and any(o.command != Command.C07 and o.status == OrderStatus.Pending for o in state.orders):
        return "Otra orden remota está pendiente de respuesta."
    if command in (Command.C04, Command.C05, Command.C06) and not args.confirmed:
        return "Requiere confirmación explícita antes del envío."

    if command == Command.C01:
        if active is not None:
            return "Ya hay una inspección activa (también pausada, trabada o regresando)."
        if state.robot != RobotState.Ready or any(a.active and a.severity == AlertSeverity.Critical for a in state.alerts):
            return "Robot no listo o falla crítica activa."
        if state.battery <= 10:
            return "Batería crítica: debe superar 10 %."
        if (not state.checks or not state.checks_property_id or args.property is None
                or state.checks_property_id != args.property.id):
            return "Completá las comprobaciones previas explícitas."
        if args.property is None:
            return "Seleccioná una vivienda válida."
        invalid = validate_property(args.property)
        if invalid:
            return invalid
        missing = missing_rooms(state, args.property)
        if missing:
            # Se avisa antes de mover el robot: a un ambiente que no existe no hay cómo llegar.
            return f"No existen en el plano cargado: {', '.join(missing)}. Editá la propiedad con ambientes del plano."
        return ""

    if command == Command.C06:
        return "" if (active is not None or state.robot == RobotState.Fallen) else "No hay inspección ni robot caído para detener."

    if active is None:
        return "No hay inspección activa; una inspección terminada no se reanuda."
    if command == Command.C02:
        return "" if active.status == MissionStatus.Running else "Solo se pausa una inspección en curso."
    if command == Command.C03:
        if active.status not in (MissionStatus.Paused, MissionStatus.Stuck):
            return "Solo se reanuda una inspección pausada o trabada."
        if state.battery <= 10:
            return "Batería crítica: debe superar 10 %."
        blocking_alert = any(a.active and a.mission_id == active.id and a.kind != AlertKind.BATTERY_LOW for a in state.alerts)
        blocked_room = any(r.blocked or r.time_ratio > 2.0 for r in active.rooms.values())
        if blocking_alert or blocked_room:
            return "Resolvé la causa; reconocer no basta."
        return ""
    if active.status not in (MissionStatus.Running, MissionStatus.Paused, MissionStatus.Stuck):
        return "No disponible durante el regreso."
    if command == Command.C05 and not state.return_possible:
        return "Trayecto de regreso no disponible."
    return ""


def _stuck_by_path(state: DomainState) -> bool:
    am = active_mission(state)
    return (am is not None and am.status == MissionStatus.Stuck
            and any(r.blocked or r.time_ratio > 2.0 for r in am.rooms.values()))


def clear_path_reason(state: DomainState, presence: bool) -> str:
    """Por qué el operador no puede confirmar ahora que despejó el paso ("" si puede). Exige estar en el lugar."""
    if not _stuck_by_path(state):
        return "Solo se confirma con la inspección trabada por un paso bloqueado o una demora."
    if not presence:
        return "Confirmá que estás en el lugar y que el paso quedó libre."
    return ""


def rejection_reason(state: DomainState, action: Any, now_ms: int) -> str:
    """Por qué el dominio ignoraría esta intención ("" si la acepta). El servidor lo devuelve como error explícito:
    responder 200 a algo que no se ejecutó hacía que la app lo diera por hecho."""
    busy = active_mission(state) is not None or any(o.status == OrderStatus.Pending for o in state.orders)
    if isinstance(action, SendCommand):
        return disabled_reason(state, action.command, now_ms, action.args)
    if isinstance(action, ClearPath):
        return clear_path_reason(state, action.presence)
    if isinstance(action, SaveProperty):
        if busy:
            return "No se pueden editar propiedades durante una inspección o con una orden pendiente."
        return property_save_reason(state, action.property)
    if isinstance(action, SetChecks):
        if busy:
            return "No se pueden cambiar las comprobaciones durante una inspección o con una orden pendiente."
        if action.value and not any(p.id == action.property_id for p in state.properties):
            return "Seleccioná una vivienda válida para las comprobaciones."
    if isinstance(action, SetScenario) and busy:
        return "El escenario se elige antes de iniciar la inspección."
    return ""


# ---------- acciones ----------

@dataclass
class SendCommand:
    command: Command
    args: CommandArgs = field(default_factory=CommandArgs)

@dataclass
class Tick: pass
@dataclass
class SetChecks:
    value: bool
    property_id: Optional[str] = None
@dataclass
class SetScenario: value: Scenario
@dataclass
class SaveProperty: property: Property
@dataclass
class SetNetwork: online: bool
@dataclass
class SetBattery: value: int
@dataclass
class SimulateFall: pass
@dataclass
class Recover: presence: bool
@dataclass
class BlockPath: pass
@dataclass
class ResolveCause: pass
@dataclass
class ClearPath: presence: bool  # el operador despejó el paso en el lugar (acción real, no de prueba)
@dataclass
class SetTimeRatio: value: float
@dataclass
class RequestStabilization: pass
@dataclass
class RejectNext: pass

# Acciones que solo existen para inyectar fallas (panel «Simulador de pruebas»).
TEST_ONLY_ACTIONS = (SetNetwork, SetBattery, SimulateFall, BlockPath, ResolveCause, SetTimeRatio,
                     RequestStabilization, RejectNext)


def transition(input_state: DomainState, action: Any, now_ms: int, robot: Optional[RobotAdapter] = None) -> DomainState:
    robot = robot or SimulatedRobot()
    s = copy.deepcopy(input_state)

    def next_id(prefix: str) -> str:
        s.sequence += 1
        return f"{prefix}-{s.sequence}"

    def add_event(text: str, mission_id: Any = _UNSET) -> None:
        if mission_id is _UNSET:
            am = active_mission(s)
            mission_id = am.id if am else None
        s.events.append(InspectionEvent(next_id("e"), now_ms, text, mission_id))

    def add_alert(text: str, severity: AlertSeverity, kind: AlertKind) -> None:
        am = active_mission(s)
        mission_id = am.id if am else None
        if any(a.active and a.text == text and a.mission_id == mission_id for a in s.alerts):
            return
        s.alerts.append(AlertItem(next_id("a"), text, severity, False, True, now_ms, None, mission_id, kind))
        add_event(text, mission_id)

    def finish_mission(status: MissionStatus) -> None:
        am = active_mission(s)
        if am is not None:
            am.status = status
            am.ended_at_ms = now_ms
            add_event(f"Inspección {status.label}; se conserva la evidencia real.", am.id)
        s.movement = False
        s.checks = False
        s.robot = RobotState.Stopped if status == MissionStatus.Aborted else RobotState.Ready

    def set_battery_level(value: int) -> None:
        v = max(0, min(100, value))
        s.battery = v
        if v <= 20:
            add_alert(
                "Batería crítica (≤10 %)" if v <= 10 else "Batería baja (≤20 %): regreso disponible",
                AlertSeverity.Critical if v <= 10 else AlertSeverity.Warning,
                AlertKind.BATTERY_CRITICAL if v <= 10 else AlertKind.BATTERY_LOW,
            )
        if v == 0:
            finish_mission(MissionStatus.Aborted)
        if v > 20:
            for a in s.alerts:
                if a.kind in (AlertKind.BATTERY_LOW, AlertKind.BATTERY_CRITICAL):
                    a.active = False
        elif v > 10:
            for a in s.alerts:
                if a.kind == AlertKind.BATTERY_CRITICAL:
                    a.active = False

    def trigger_block() -> None:
        am = active_mission(s)
        if am is not None and am.status == MissionStatus.Returning:
            # Ya no hay ambiente que trabar ni comando que lo destrabe (solo C06): se cierra con lo recorrido y el
            # robot queda detenido fuera de P hasta la recuperación presencial.
            add_alert("Regreso bloqueado: el robot quedó fuera del punto seguro. Retiralo presencialmente",
                      AlertSeverity.Critical, AlertKind.RETURN_BLOCKED)
            finish_mission(MissionStatus.Incomplete)
            s.robot = RobotState.Stopped
            s.location = "Fuera del punto seguro"
            return
        if am is None or am.index >= len(am.property.route):
            return
        room = am.rooms.get(am.property.route[am.index])
        if room is None:
            return
        am.status = MissionStatus.Stuck
        room.blocked = True
        s.movement = False
        add_alert("Paso bloqueado: requiere intervención independiente del conteo", AlertSeverity.Warning,
                  AlertKind.BLOCKED_PATH)

    def current_room() -> tuple[Optional[Mission], Optional[RoomResult]]:
        am = active_mission(s)
        if am is None or am.index >= len(am.property.route):
            return am, None
        return am, am.rooms.get(am.property.route[am.index])

    def find_order(order_id: str) -> Optional[DomainOrder]:
        return next((o for o in s.orders if o.id == order_id), None)

    def accept_order(order_id: str) -> Optional[DomainOrder]:
        order = find_order(order_id)
        if order is None:
            return None
        am = active_mission(s)
        assigned = am.id if am else None
        cmd = order.command
        if cmd == Command.C01:
            prop = order.args.property
            if prop is None:
                return order
            mission_id = next_id("m")
            s.missions.append(Mission(
                id=mission_id, property=copy.deepcopy(prop), scenario=s.scenario, status=MissionStatus.Running,
                rooms={r: RoomResult() for r in prop.rooms}, index=0, started_at_ms=now_ms,
                operator=order.args.operator,
            ))
            assigned = mission_id
            s.robot = RobotState.Busy
            s.movement = False
            s.scenario_fired = False
            s.checks = False
            s.next_step_ms = now_ms + 1000
        elif cmd == Command.C02 and am:
            am.status = MissionStatus.Paused
            s.movement = False
        elif cmd == Command.C03 and am:
            am.status = MissionStatus.Running
            s.movement = False
            s.next_step_ms = now_ms + 1000
        elif cmd == Command.C04:
            finish_mission(MissionStatus.Cancelled)
        elif cmd == Command.C05 and am:
            am.status = MissionStatus.Returning
            s.movement = False
            s.next_step_ms = now_ms + 2000
        elif cmd == Command.C06:
            finish_mission(MissionStatus.Aborted)
        elif cmd == Command.C07:
            alert = next((a for a in s.alerts if a.id == order.args.alert_id), None)
            if alert is not None:
                assigned = alert.mission_id
                alert.acknowledged = True
                alert.acknowledged_at_ms = now_ms
                add_event(f"{alert.id}: alerta reconocida localmente; causa {'activa' if alert.active else 'resuelta'}.", alert.mission_id)
        order.mission_id = assigned
        return order

    def reject(order: DomainOrder, reason: str) -> None:
        order.status = OrderStatus.Rejected
        order.reason = reason
        order.effect = "sin ejecución"
        order.updated_at_ms = now_ms
        add_event(f"{order.id}: rechazada — {reason}", order.mission_id)

    # ---- despacho ----
    if isinstance(action, SendCommand):
        reason = disabled_reason(s, action.command, now_ms, action.args)
        if reason:
            return s
        is_local = action.command == Command.C07
        order_id = next_id("o")
        am = active_mission(s)
        order = DomainOrder(
            id=order_id, command=action.command,
            status=OrderStatus.Confirmed if is_local else OrderStatus.Pending,
            created_at_ms=now_ms, updated_at_ms=now_ms, reason="",
            effect="reconocimiento local; causa sin resolver" if is_local else "sin aceptación",
            args=action.args, mission_id=am.id if am else None,
        )
        s.orders.append(order)
        add_event(f"{order_id} {action.command.code}: {order.status.label}")
        if is_local:
            accept_order(order_id)

    elif isinstance(action, SetChecks):
        if active_mission(s) is None and not any(o.status == OrderStatus.Pending for o in s.orders):
            valid_id = next((p.id for p in s.properties if p.id == action.property_id), None)
            s.checks = action.value and valid_id is not None
            s.checks_property_id = valid_id

    elif isinstance(action, SetScenario):
        if active_mission(s) is None and not any(o.status == OrderStatus.Pending for o in s.orders):
            s.scenario = action.value

    elif isinstance(action, SaveProperty):
        if (active_mission(s) is None and not any(o.status == OrderStatus.Pending for o in s.orders)
                and not property_save_reason(s, action.property)):
            clean = copy.deepcopy(action.property)
            clean.name = clean.name.strip()
            clean.address = clean.address.strip()
            idx = next((i for i, p in enumerate(s.properties) if p.id == clean.id), None)
            if idx is None:
                s.properties.append(clean)
            else:
                s.properties[idx] = clean
            s.checks = False
            s.checks_property_id = None
            add_event("Vivienda y recorrido guardados")

    elif isinstance(action, RejectNext):
        s.reject_next = True

    elif isinstance(action, SetNetwork):
        was_online = s.link
        s.link = action.online
        if not action.online and was_online:
            s.reconciled = False
            for o in s.orders:
                if o.status == OrderStatus.Pending:
                    o.interrupted = True
            add_alert("Enlace interrumpido: movimiento físico no verificable", AlertSeverity.Warning, AlertKind.LINK_LOST)
        elif action.online and not was_online:
            for o in s.orders:
                if o.status == OrderStatus.Pending:
                    o.interrupted = True
                elif o.effect == "aceptada; esperando telemetría":
                    o.effect = "no verificado por corte; no se reenvía"
            s.movement = False
            s.last_update_ms = now_ms
            s.reconciled = True
            for a in s.alerts:
                if a.kind == AlertKind.LINK_LOST:
                    a.active = False
            am = active_mission(s)
            if am is not None:
                if am.status == MissionStatus.Returning:
                    s.location = "P" if robot.returned(s) else "Fuera del punto seguro"
                    finish_mission(MissionStatus.Incomplete)
                else:
                    am.status = MissionStatus.Paused
            add_event("Reconexión: estado reconciliado, sin movimiento ni reenvío. Requiere acción nueva.")

    elif isinstance(action, SetBattery):
        set_battery_level(action.value)

    elif isinstance(action, SimulateFall):
        add_alert("Caída del robot: inspección abortada. Requiere comprobación presencial",
                  AlertSeverity.Critical, AlertKind.FALL)
        finish_mission(MissionStatus.Aborted)
        s.robot = RobotState.Fallen

    elif isinstance(action, Recover):
        if action.presence and s.battery > 10 and active_mission(s) is None:
            s.robot = RobotState.Ready
            s.location = "P"  # la persona en el lugar deja el robot en el punto seguro
            s.movement = False
            s.checks = False
            for a in s.alerts:
                if a.kind in (AlertKind.FALL, AlertKind.RETURN_BLOCKED):
                    a.active = False
            add_event("Recuperación presencial: solo robot listo; iniciar una inspección nueva.")

    elif isinstance(action, BlockPath):
        trigger_block()

    elif isinstance(action, SetTimeRatio):
        am, room = current_room()
        if am is not None and room is not None:
            stuck = action.value > 2.0
            room.time_ratio = action.value
            if stuck:
                am.status = MissionStatus.Stuck
                s.movement = False
                add_alert("El tramo tarda más del doble de lo previsto: el robot quedó trabado", AlertSeverity.Warning,
                          AlertKind.DELAY)

    elif isinstance(action, RequestStabilization):
        am, room = current_room()
        if am is not None and room is not None:
            room.stabilization_requests += 1
            count = room.stabilization_requests
            if count >= 2:
                am.status = MissionStatus.Paused
            add_event("Pedido de estabilización del tramo")
            if count >= 2:
                s.movement = False
                add_alert("Segundo pedido de estabilización: pausa obligatoria", AlertSeverity.Warning,
                          AlertKind.STABILIZATION)

    elif isinstance(action, ResolveCause):
        am = active_mission(s)
        if am is not None:
            for r in am.rooms.values():
                r.blocked = False
                r.time_ratio = 1.0
            for a in s.alerts:
                if (a.mission_id == am.id and a.kind not in _CAUSE_OUTSIDE_SITE
                        and a.severity != AlertSeverity.Critical):
                    a.active = False
            add_event("Causa de paso/demora/estabilización resuelta; no reanuda.")

    elif isinstance(action, ClearPath):
        # Solo despeja el tramo y apaga sus alertas; reanudar sigue siendo una orden nueva (C03).
        if not clear_path_reason(s, action.presence):
            am = active_mission(s)
            for r in am.rooms.values():
                r.blocked = False
                r.time_ratio = 1.0
            for a in s.alerts:
                if a.mission_id == am.id and a.kind in (AlertKind.BLOCKED_PATH, AlertKind.DELAY):
                    a.active = False
            add_event("El operador confirmó en el lugar que despejó el paso; no reanuda.")

    elif isinstance(action, Tick):
        _tick(s, now_ms, robot, add_event, accept_order, reject, finish_mission, set_battery_level,
              trigger_block, add_alert, find_order)

    return s


def _tick(s, now_ms, robot, add_event, accept_order, reject, finish_mission, set_battery_level,
          trigger_block, add_alert, find_order) -> None:
    # 1) Vencimiento de órdenes pendientes (5 s sin respuesta, sin reenvío).
    for pending in [o for o in s.orders if o.status == OrderStatus.Pending and now_ms - o.created_at_ms >= ORDER_TIMEOUT_MS]:
        pending.status = OrderStatus.NoResponse
        pending.reason = "5 s sin respuesta; no se reenvía"
        pending.updated_at_ms = now_ms
        add_event(f"{pending.id}: sin respuesta")

    if not s.link:
        return
    s.last_update_ms = now_ms

    # 2) Verificar por telemetría el efecto de órdenes confirmadas.
    for order in [o for o in s.orders if o.status == OrderStatus.Confirmed
                  and o.effect == "aceptada; esperando telemetría" and now_ms - o.updated_at_ms >= 1000]:
        target = next((m for m in s.missions if m.id == order.mission_id), None)
        live = active_mission(s)
        moving = order.command in (Command.C01, Command.C03, Command.C05)
        if moving:
            expected = MissionStatus.Returning if order.command == Command.C05 else MissionStatus.Running
            valid = live is not None and live.id == order.mission_id and live.status == expected and s.robot == RobotState.Busy
        elif order.command == Command.C02:
            valid = target is not None and target.status == MissionStatus.Paused
        elif order.command == Command.C04:
            valid = target is not None and target.status == MissionStatus.Cancelled
        elif order.command == Command.C06:
            valid = s.robot == RobotState.Stopped
        else:
            valid = True
        order.effect = "efecto verificado en la telemetría" if valid else "efecto no verificado: estado cambió; no se ejecuta ni reenvía"
        order.updated_at_ms = now_ms
        if moving and valid:
            s.movement = True
        add_event(f"{order.id}: {order.effect}", order.mission_id)

    # 3) Decidir (aceptar / rechazar) las órdenes pendientes tras 1 s.
    for order in [o for o in s.orders if o.status == OrderStatus.Pending and not o.interrupted
                  and now_ms - o.created_at_ms >= ORDER_DECISION_MS]:
        if s.reject_next:
            s.reject_next = False
            reject(order, "El robot rechazó la orden. Revisá el estado antes de volver a intentar.")
            continue
        check_state = copy.copy(s)
        check_state.orders = [o for o in s.orders if o.id != order.id]
        reason = disabled_reason(check_state, order.command, now_ms, order.args)
        if reason:
            reject(order, reason)
        else:
            order.status = OrderStatus.Confirmed
            order.effect = "aceptada; esperando telemetría"
            order.updated_at_ms = now_ms
            accepted = accept_order(order.id)
            add_event(f"{order.id}: confirmada", (accepted.mission_id if accepted and accepted.mission_id else order.mission_id))

    # 4) Avance de la misión viva a través del robot.
    live = active_mission(s)
    if live is None or not s.movement or now_ms < s.next_step_ms:
        return
    s.next_step_ms = now_ms + 1000

    if live.status == MissionStatus.Returning:
        if not robot.returned(s):
            return
        if s.battery > 21:
            s.battery -= 1
        s.location = "P"
        finish_mission(MissionStatus.Completed if compute_report(live)["progress"] == 100 else MissionStatus.Incomplete)
        return
    if live.status != MissionStatus.Running:
        return
    if live.index >= len(live.property.route):
        return

    room_name = live.property.route[live.index]
    room = live.rooms[room_name]
    step = robot.advance(s, live)
    s.battery = step.battery
    room.coverage = step.coverage
    room.ids = step.object_ids
    s.location = room_name

    if not s.scenario_fired:
        s.scenario_fired = True
        if live.scenario == Scenario.LowBattery:
            set_battery_level(20)
        elif live.scenario == Scenario.Blocked:
            trigger_block()
        elif live.scenario == Scenario.Disconnect:
            s.link = False
            s.reconciled = False
            add_alert("Enlace interrumpido: movimiento físico no verificable", AlertSeverity.Warning, AlertKind.LINK_LOST)

    if step.coverage >= 1.0:
        add_event(f"Ambiente {room_name}: {len(room.ids)} obstáculos únicos; cobertura completa.")
        live.index += 1
        if live.index >= len(live.property.route):
            live.status = MissionStatus.Returning
            s.location = "Regresando a P"
