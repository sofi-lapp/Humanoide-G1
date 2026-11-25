"""Datos iniciales de ejemplo (los mismos que `MockData.createDemoState` de la app)."""
from __future__ import annotations

from .models import (
    AlertItem, AlertKind, AlertSeverity, Command, DomainOrder, DomainState, InspectionEvent, Mission,
    MissionStatus, OrderStatus, Property, RobotState, RoomResult, Scenario, now_ms,
)


def demo_state(now: int | None = None) -> DomainState:
    now = now or now_ms()

    def ago(minutes: int) -> int:
        return now - minutes * 60_000

    def done(ids: list[str] | None = None) -> RoomResult:
        return RoomResult(ids=ids or [], coverage=1.0)

    araoz = Property("p-demo-1", "Depto. Aráoz", "Aráoz 2147, Palermo", ["Living", "Cocina", "Dormitorio", "Baño"])
    olivos = Property("p-demo-2", "Casa Olivos", "Juan B. Justo 1632, Olivos", ["Hall", "Living", "Cocina", "Dormitorio", "Patio"])
    dorrego = Property("p-demo-3", "Loft Dorrego", "Dorrego 1745, Chacarita", ["Acceso", "Living", "Cocina", "Entrepiso"])

    missions = [
        Mission("m-1", araoz, Scenario.Normal, MissionStatus.Completed, {
            "Living": done(["silla-1"]), "Cocina": done(["caja-1", "banqueta-1"]),
            "Dormitorio": done(), "Baño": done(["cesto-1"]),
        }, 4, ago(180), ago(171)),
        Mission("m-2", olivos, Scenario.ExcessObstacles, MissionStatus.Completed, {
            "Hall": done(["paragüero-1"]), "Living": done(["mesa-1", "sillón-1"]),
            "Cocina": done(["caja-2", "silla-2", "carrito-1", "bolsa-1", "balde-1", "cesto-2"]),
            "Dormitorio": done(["valija-1"]), "Patio": done(),
        }, 5, ago(1590), ago(1579)),
        Mission("m-3", dorrego, Scenario.Disconnect, MissionStatus.Aborted, {
            "Acceso": done(["maceta-1"]), "Living": RoomResult(ids=["mesa-baja-1"], coverage=0.5),
            "Cocina": RoomResult(), "Entrepiso": RoomResult(),
        }, 1, ago(3020), ago(3016)),
    ]
    orders = [
        DomainOrder("o-1", Command.C01, OrderStatus.Confirmed, ago(180), ago(179), effect="inspección iniciada", mission_id="m-1"),
        DomainOrder("o-2", Command.C01, OrderStatus.Confirmed, ago(1590), ago(1589), effect="inspección iniciada", mission_id="m-2"),
        DomainOrder("o-3", Command.C01, OrderStatus.NoResponse, ago(3020), ago(3016),
                    reason="Enlace interrumpido durante la inspección", effect="sin ejecución restaurada", mission_id="m-3"),
    ]
    alerts = [
        AlertItem("a-1", "Obstáculo alto detectado en cocina", AlertSeverity.Warning, True, False, ago(165), ago(160), "m-1",
                  AlertKind.OBSTACLES),
        AlertItem("a-2", "Exceso de obstáculos en cocina", AlertSeverity.Warning, True, False, ago(1581), ago(1575), "m-2",
                  AlertKind.OBSTACLES),
        AlertItem("a-3", "Pérdida de enlace durante inspección", AlertSeverity.Critical, True, False, ago(3017), ago(3010), "m-3",
                  AlertKind.LINK_LOST),
    ]
    events = [
        InspectionEvent("e-1", ago(180), "Inspección iniciada en Depto. Aráoz", "m-1"),
        InspectionEvent("e-2", ago(171), "Inspección completada y regreso al punto seguro", "m-1"),
        InspectionEvent("e-3", ago(1581), "Umbral de obstáculos superado", "m-2"),
        InspectionEvent("e-4", ago(3016), "Inspección abortada por pérdida de enlace", "m-3"),
    ]
    return DomainState(
        properties=[araoz, olivos, dorrego], missions=missions, orders=orders, alerts=alerts, events=events,
        robot=RobotState.Ready, battery=92, link=True, last_update_ms=now, location="P",
        sequence=4, next_step_ms=now + 1000,
    )
