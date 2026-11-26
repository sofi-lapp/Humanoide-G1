"""Modelos del dominio. Espejan 1:1 a `HabitatModels.kt` de la app Android, de modo que el JSON
(camelCase, enums por nombre) se pueda leer directamente del lado del cliente."""
from __future__ import annotations

import dataclasses
import enum
import time
from dataclasses import dataclass, field
from typing import Any, Optional


class Command(enum.Enum):
    C01 = "Iniciar inspección"
    C02 = "Pausar inspección"
    C03 = "Reanudar inspección"
    C04 = "Cancelar inspección"
    C05 = "Volver al punto seguro"
    C06 = "Detención operativa"
    C07 = "Reconocer alerta"

    @property
    def code(self) -> str:
        return self.name

    @property
    def label(self) -> str:
        return self.value


class OrderStatus(enum.Enum):
    Pending = "pendiente"
    Confirmed = "confirmada"
    Rejected = "rechazada"
    NoResponse = "sin respuesta"

    @property
    def label(self) -> str:
        return self.value


class MissionStatus(enum.Enum):
    Running = "en curso"
    Paused = "pausada"
    Stuck = "trabada"
    Returning = "regresando"
    Completed = "completada"
    Incomplete = "incompleta"
    Cancelled = "cancelada"
    Aborted = "abortada"

    @property
    def label(self) -> str:
        return self.value

    @property
    def is_terminal(self) -> bool:
        return self in (
            MissionStatus.Completed,
            MissionStatus.Incomplete,
            MissionStatus.Cancelled,
            MissionStatus.Aborted,
        )


class Scenario(enum.Enum):
    Normal = "normal"
    LowBattery = "batería baja"
    Disconnect = "desconexión"
    Blocked = "paso bloqueado"
    ExcessObstacles = "exceso de obstáculos"

    @property
    def label(self) -> str:
        return self.value


class AlertSeverity(enum.Enum):
    Warning = "advertencia"
    Critical = "crítica"


class AlertKind(enum.Enum):
    """Qué causó la alerta. Las reglas comparan esto, nunca el texto que se muestra (que puede cambiar)."""
    BATTERY_LOW = "batería baja"
    BATTERY_CRITICAL = "batería crítica"
    FALL = "caída"
    BLOCKED_PATH = "paso bloqueado"
    RETURN_BLOCKED = "regreso bloqueado"
    LINK_LOST = "enlace interrumpido"
    OBSTACLES = "obstáculos"
    STABILIZATION = "estabilización"
    DELAY = "demora"
    OTHER = "otra"


class RobotState(enum.Enum):
    Ready = "listo"
    Busy = "ocupado"
    Stopped = "detenido"
    Fallen = "caído"


def now_ms() -> int:
    return int(time.time() * 1000)


@dataclass
class OperatorSession:
    """Quien tiene la autoridad sobre el robot. Vive en memoria: si el servidor se reinicia, la app la vuelve a abrir.
    La sesión pertenece a un dispositivo (`device_id`, secreto): el nombre es público y no alcanza para reabrirla."""
    token: str
    operator: str
    last_seen_ms: int
    device_id: str = field(default="", repr=False)  # nunca sale en instantáneas ni en logs


@dataclass
class Property:
    id: str
    name: str
    address: str
    rooms: list[str]
    route: list[str] = field(default_factory=list)

    def __post_init__(self) -> None:
        if not self.route:
            self.route = list(self.rooms)


@dataclass
class RoomResult:
    ids: list[str] = field(default_factory=list)
    coverage: float = 0.0
    blocked: bool = False
    time_ratio: float = 1.0
    stabilization_requests: int = 0


@dataclass
class Mission:
    id: str
    property: Property
    scenario: Scenario
    status: MissionStatus
    rooms: dict[str, RoomResult]
    index: int
    started_at_ms: int
    ended_at_ms: Optional[int] = None
    operator: Optional[str] = None  # quién la inició (sesión de operador); None en el historial anterior


@dataclass
class CommandArgs:
    property: Optional[Property] = None
    confirmed: bool = False
    presence: bool = False
    alert_id: Optional[str] = None
    # Quién envió la orden. Lo pone el servidor con la sesión vigente (lo que mande el cliente se descarta).
    operator: Optional[str] = None


@dataclass
class DomainOrder:
    id: str
    command: Command
    status: OrderStatus
    created_at_ms: int
    updated_at_ms: int
    reason: str = ""
    effect: str = ""
    args: CommandArgs = field(default_factory=CommandArgs)
    interrupted: bool = False
    mission_id: Optional[str] = None


@dataclass
class AlertItem:
    id: str
    text: str
    severity: AlertSeverity
    acknowledged: bool
    active: bool
    occurred_at_ms: int
    acknowledged_at_ms: Optional[int] = None
    mission_id: Optional[str] = None
    kind: AlertKind = AlertKind.OTHER


@dataclass
class InspectionEvent:
    id: str
    at_ms: int
    text: str
    mission_id: Optional[str] = None


@dataclass
class DomainState:
    properties: list[Property] = field(default_factory=list)
    missions: list[Mission] = field(default_factory=list)
    orders: list[DomainOrder] = field(default_factory=list)
    alerts: list[AlertItem] = field(default_factory=list)
    events: list[InspectionEvent] = field(default_factory=list)
    robot: RobotState = RobotState.Ready
    battery: int = 100
    link: bool = True
    last_update_ms: int = field(default_factory=now_ms)
    movement: bool = False
    location: str = "P"
    checks: bool = False
    checks_property_id: Optional[str] = None
    reconciled: bool = True
    return_possible: bool = True
    scenario: Scenario = Scenario.Normal
    scenario_fired: bool = False
    reject_next: bool = False
    warning: str = ""
    sequence: int = 0
    next_step_ms: int = field(default_factory=lambda: now_ms() + 1000)
    # Ambientes que existen en el plano cargado (los publica el adaptador de robot); None = sin plano, vale cualquiera.
    available_rooms: Optional[list[str]] = None


# ---------- serialización JSON (camelCase) ----------

def _camel(name: str) -> str:
    head, *rest = name.split("_")
    return head + "".join(p.capitalize() for p in rest)


def to_json(obj: Any) -> Any:
    if dataclasses.is_dataclass(obj) and not isinstance(obj, type):
        return {_camel(f.name): to_json(getattr(obj, f.name)) for f in dataclasses.fields(obj)}
    if isinstance(obj, enum.Enum):
        return obj.name
    if isinstance(obj, dict):
        return {k: to_json(v) for k, v in obj.items()}  # claves (p. ej. nombres de ambientes) intactas
    if isinstance(obj, (list, tuple)):
        return [to_json(v) for v in obj]
    return obj


def property_from_json(d: dict[str, Any]) -> Property:
    rooms = [str(r) for r in d.get("rooms", [])]
    route = [str(r) for r in d.get("route", rooms)]
    return Property(
        id=str(d.get("id", "")),
        name=str(d.get("name", "")),
        address=str(d.get("address", "")),
        rooms=rooms,
        route=route,
    )


def args_from_json(d: Optional[dict[str, Any]]) -> CommandArgs:
    d = d or {}
    prop = d.get("property")
    return CommandArgs(
        property=property_from_json(prop) if prop else None,
        confirmed=bool(d.get("confirmed", False)),
        presence=bool(d.get("presence", False)),
        alert_id=d.get("alertId"),
        operator=d.get("operator"),
    )


def state_from_json(d: dict[str, Any]) -> DomainState:
    def room(r: dict[str, Any]) -> RoomResult:
        return RoomResult(
            ids=list(r["ids"]), coverage=float(r["coverage"]), blocked=bool(r["blocked"]),
            time_ratio=float(r["timeRatio"]), stabilization_requests=int(r["stabilizationRequests"]),
        )

    def mission(m: dict[str, Any]) -> Mission:
        return Mission(
            id=m["id"], property=property_from_json(m["property"]), scenario=Scenario[m["scenario"]],
            status=MissionStatus[m["status"]], rooms={k: room(v) for k, v in m["rooms"].items()},
            index=int(m["index"]), started_at_ms=int(m["startedAtMs"]), ended_at_ms=m.get("endedAtMs"),
            operator=m.get("operator"),  # los estados guardados antes de este campo no lo traen
        )

    def order(o: dict[str, Any]) -> DomainOrder:
        return DomainOrder(
            id=o["id"], command=Command[o["command"]], status=OrderStatus[o["status"]],
            created_at_ms=int(o["createdAtMs"]), updated_at_ms=int(o["updatedAtMs"]),
            reason=o.get("reason", ""), effect=o.get("effect", ""), args=args_from_json(o.get("args")),
            interrupted=bool(o.get("interrupted", False)), mission_id=o.get("missionId"),
        )

    def alert(a: dict[str, Any]) -> AlertItem:
        return AlertItem(
            id=a["id"], text=a["text"], severity=AlertSeverity[a["severity"]],
            acknowledged=bool(a["acknowledged"]), active=bool(a["active"]),
            occurred_at_ms=int(a["occurredAtMs"]), acknowledged_at_ms=a.get("acknowledgedAtMs"),
            mission_id=a.get("missionId"),
            # Los estados guardados antes de `kind` no lo traen: quedan como OTHER.
            kind=AlertKind.__members__.get(a.get("kind") or "OTHER", AlertKind.OTHER),
        )

    return DomainState(
        properties=[property_from_json(p) for p in d["properties"]],
        missions=[mission(m) for m in d["missions"]],
        orders=[order(o) for o in d["orders"]],
        alerts=[alert(a) for a in d["alerts"]],
        events=[InspectionEvent(e["id"], int(e["atMs"]), e["text"], e.get("missionId")) for e in d["events"]],
        robot=RobotState[d["robot"]], battery=int(d["battery"]), link=bool(d["link"]),
        last_update_ms=int(d["lastUpdateMs"]), movement=bool(d["movement"]), location=d["location"],
        checks=bool(d["checks"]) and any(p["id"] == d.get("checksPropertyId") for p in d["properties"]),
        checks_property_id=d.get("checksPropertyId"),
        reconciled=bool(d["reconciled"]), return_possible=bool(d["returnPossible"]),
        scenario=Scenario[d["scenario"]], scenario_fired=bool(d["scenarioFired"]),
        reject_next=bool(d["rejectNext"]), warning=d.get("warning", ""), sequence=int(d["sequence"]),
        next_step_ms=int(d["nextStepMs"]),
        available_rooms=d.get("availableRooms"),
    )
