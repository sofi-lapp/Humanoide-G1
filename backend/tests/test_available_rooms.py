"""Los ambientes que existen en el plano cargado se publican y C01 no arranca con un ambiente que no existe."""
import asyncio

from habitat import domain
from habitat.models import Command, CommandArgs, Property, state_from_json, to_json
from habitat.robot import SimulatedRobot
from habitat.seed import demo_state
from habitat.server import Runtime
from habitat.store import Store

T = 1_700_000_000_000


def ready(rooms_available):
    s = demo_state(T)
    s.available_rooms = rooms_available
    return domain.transition(s, domain.SetChecks(True, s.properties[0].id), T)


def reason(state, rooms):
    prop = Property(state.properties[0].id, "Prueba", "Calle de prueba 123", rooms)
    return domain.disabled_reason(state, Command.C01, T, CommandArgs(property=prop))


def test_c01_rejects_rooms_missing_from_the_loaded_plan():
    msg = reason(ready(["Living", "Cocina", "Baño"]), ["Living", "Balcón", "Lavadero"])
    assert "Balcón" in msg and "Lavadero" in msg and "plano" in msg


def test_room_names_match_without_accents_or_case():
    assert reason(ready(["Living", "Baño", "Dormitorio 2"]), ["living", "BANO", "dormitorio  2"]) == ""


def test_without_a_plan_any_room_is_allowed():
    assert reason(ready(None), ["Balcón"]) == ""


def test_available_rooms_travel_in_the_json_contract():
    s = ready(["Living", "Baño"])
    assert to_json(s)["availableRooms"] == ["Living", "Baño"]
    assert state_from_json(to_json(s)).available_rooms == ["Living", "Baño"]
    del_key = to_json(s)
    del_key.pop("availableRooms")
    assert state_from_json(del_key).available_rooms is None  # estados guardados antes de este cambio


class PlanRobot(SimulatedRobot):
    def available_rooms(self):
        return ["Living", "Cocina"]


def test_runtime_publishes_the_rooms_of_the_robot_plan():
    runtime = Runtime(Store(":memory:"), PlanRobot())
    assert runtime.state.available_rooms == ["Living", "Cocina"]
    asyncio.run(runtime.tick())
    assert runtime.snapshot()["state"]["availableRooms"] == ["Living", "Cocina"]


def test_simulated_robot_has_no_plan():
    assert SimulatedRobot().available_rooms() is None
