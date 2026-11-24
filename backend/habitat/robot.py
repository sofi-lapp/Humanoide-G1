"""Frontera con el robot.

El dominio nunca habla con MuJoCo ni con el SDK de Unitree: pide al adaptador que avance un paso de la
inspección y recibe lo observado. Hoy hay un adaptador simulado (el mismo comportamiento nominal que tenía
la app). Más adelante se agregan `MuJoCoRobot` (simulador del G1) y `UnitreeRobot` (G1 real, unitree_sdk2)
implementando esta misma interfaz, sin tocar el dominio ni la app.
"""
from __future__ import annotations

import math
from dataclasses import dataclass
from typing import Protocol

from .models import DomainState, Mission, Scenario


@dataclass
class Advance:
    coverage: float      # cobertura del ambiente actual tras este paso (0..1)
    object_ids: list[str]  # objetos únicos vistos en el ambiente actual (acumulados)
    battery: int         # batería tras este paso (%)


class RobotAdapter(Protocol):
    name: str

    def advance(self, state: DomainState, mission: Mission) -> Advance:
        """Avanza un paso por el ambiente actual de la misión y devuelve lo observado."""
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
