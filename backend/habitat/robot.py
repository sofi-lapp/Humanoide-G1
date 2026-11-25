"""Frontera con el robot.

El dominio nunca habla con MuJoCo ni con el SDK de Unitree: pide al adaptador que avance un paso de la
inspección y recibe lo observado. Hay dos adaptadores: `SimulatedRobot` (el comportamiento nominal que tenía la app)
y `MuJoCoRobot` (el G1 caminando en el simulador, en `mujoco_robot.py`). Más adelante se agrega `UnitreeRobot`
(G1 real, unitree_sdk2) implementando esta misma interfaz, sin tocar el dominio ni la app.

Además de `advance`, el servidor le pasa al robot cada estado ya decidido (`sync`), para que un robot físico se
detenga, pause o vuelva al punto seguro, y le pregunta si pasó algo que el dominio no puede inferir (`incident`).
"""
from __future__ import annotations

import enum
import math
from dataclasses import dataclass
from typing import Optional, Protocol

from .models import DomainState, Mission, Scenario


@dataclass
class Advance:
    coverage: float      # cobertura del ambiente actual tras este paso (0..1)
    object_ids: list[str]  # objetos únicos vistos en el ambiente actual (acumulados)
    battery: int         # batería tras este paso (%)


class Incident(enum.Enum):
    Fall = "caída"
    Blocked = "paso bloqueado"


class RobotAdapter(Protocol):
    name: str

    def advance(self, state: DomainState, mission: Mission) -> Advance:
        """Avanza un paso por el ambiente actual de la misión y devuelve lo observado."""
        ...

    def sync(self, state: DomainState) -> None:
        """Recibe el estado ya decidido por el dominio (tras cada tick y cada acción)."""
        ...

    def incident(self) -> Optional[Incident]:
        """Incidente físico detectado por el robot desde la última consulta, si hubo."""
        ...

    def returned(self, state: DomainState) -> bool:
        """True cuando el robot ya está en el punto seguro P (cierra una inspección que estaba regresando)."""
        ...

    def available_rooms(self) -> Optional[list[str]]:
        """Ambientes del plano que el robot puede recorrer (nombres para mostrar); None si no tiene plano."""
        ...


class SimulatedRobot:
    """Robot simulado y determinista: cuatro pasos por ambiente, conteos nominales por posición."""

    name = "simulado"
    NOMINAL_COUNTS = (1, 2, 0, 1)

    def advance(self, state: DomainState, mission: Mission) -> Advance:
        room_name = mission.property.route[mission.index]
        current = mission.rooms[room_name]
        coverage = min(current.coverage + 0.25, 1.0)
        if mission.scenario == Scenario.ExcessObstacles and mission.index == 0:
            count = 6
        else:
            count = self.NOMINAL_COUNTS[mission.index % len(self.NOMINAL_COUNTS)]
        ids = list(current.ids)
        for i in range(math.ceil(count * coverage)):
            object_id = f"{room_name}:objeto-{i + 1}"
            if object_id not in ids:
                ids.append(object_id)
        battery = state.battery - 1 if state.battery > 21 else state.battery
        return Advance(coverage=coverage, object_ids=ids, battery=battery)

    def sync(self, state: DomainState) -> None:
        pass

    def incident(self) -> Optional[Incident]:
        return None

    def returned(self, state: DomainState) -> bool:
        return True

    def available_rooms(self) -> Optional[list[str]]:
        return None
