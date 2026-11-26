"""Genera las vistas esperadas de `contract/parity/*.json` corriendo el dominio Python (la fuente de verdad).

Las reglas viven dos veces: `habitat/domain.py` (decide cuando hay backend) y `HabitatDomain.kt` (decide en demo y
habilita los botones). Cada escena es un estado inicial (la semilla demo), una lista de pasos `{at_ms, action}` con
el mismo JSON que `POST /api/actions` (más `{"type": "Tick"}`) y, tras cada paso, una vista compacta del estado.
La app reproduce las escenas y compara paso a paso.

Uso (desde backend/):
    python -m tools.parity_fixtures          # reescribe los `expect` y la semilla
    python -m tools.parity_fixtures --check  # falla si lo grabado no coincide (lo mismo que el test)
"""
from __future__ import annotations

import json
import sys
from pathlib import Path
from typing import Any

from habitat import domain
from habitat.models import Command, CommandArgs, DomainState, to_json
from habitat.seed import demo_state
from habitat.server import parse_action

CONTRACT_DIR = Path(__file__).resolve().parents[2] / "contract" / "parity"
SEED_FILE = CONTRACT_DIR / "seed" / "demo_state.json"
T0 = 1_700_000_000_000
# Comandos cuya habilitación se compara. C07 depende de la alerta elegida: lo cubren los pasos que lo envían.
PROBED = (Command.C01, Command.C02, Command.C03, Command.C04, Command.C05, Command.C06)


def scenario_files() -> list[Path]:
    return sorted(CONTRACT_DIR.glob("*.json"))


def load(path: Path) -> dict[str, Any]:
    return json.loads(path.read_text(encoding="utf-8"))


def initial_state(scenario: dict[str, Any]) -> DomainState:
    t0 = scenario.get("t0", T0)
    s = demo_state(t0)
    initial = scenario.get("initial", {})
    if "availableRooms" in initial:
        s.available_rooms = initial["availableRooms"]
    return s


def probe_args(state: DomainState, command: Command, probe_property: str | None) -> CommandArgs:
    if command == Command.C01:
        prop = next((p for p in state.properties if p.id == probe_property), state.properties[0])
        return CommandArgs(property=prop)
    return CommandArgs(confirmed=command in (Command.C04, Command.C05, Command.C06))


def view(state: DomainState, now: int, seed_missions: set[str], seed_orders: set[str],
         probe_property: str | None) -> dict[str, Any]:
    """Vista compacta y normalizada: lo que decide el dominio, sin textos de eventos ni marcas de tiempo."""
    return {
        "sequence": state.sequence,
        "missions": [{
            "id": m.id, "status": m.status.name, "index": m.index, "operator": m.operator,
            "progress": domain.compute_report(m)["progress"], "verdict": domain.compute_report(m)["verdict"],
            "rooms": {name: {"coverage": r.coverage, "blocked": r.blocked, "ids": len(set(r.ids))}
                      for name, r in m.rooms.items()},
        } for m in state.missions if m.id not in seed_missions],
        "robot": state.robot.name,
        "location": state.location,
        "link": state.link,
        "movement": state.movement,
        "battery": state.battery,
        "checks": state.checks,
        "checksPropertyId": state.checks_property_id,
        "alerts": [a.kind.name for a in state.alerts if a.active],
        "orders": [f"{o.id} {o.command.name} {o.status.name}" for o in state.orders if o.id not in seed_orders],
        "disabled": {c.name: domain.disabled_reason(state, c, now, probe_args(state, c, probe_property)) for c in PROBED},
        # «Ya despejé el paso» (ClearPath) con la presencia confirmada: lo habilita la app igual que el servidor.
        "clearPath": domain.clear_path_reason(state, presence=True),
    }


def to_action(body: dict[str, Any]) -> Any:
    return domain.Tick() if body["type"] == "Tick" else parse_action(body, allow_test_actions=True)


def run(scenario: dict[str, Any]) -> list[dict[str, Any]]:
    """Corre la escena y devuelve la vista tras cada paso."""
    t0 = scenario.get("t0", T0)
    s = initial_state(scenario)
    seed_missions = {m.id for m in s.missions}
    seed_orders = {o.id for o in s.orders}
    views = []
    for step in scenario["steps"]:
        now = t0 + step["at_ms"]
        s = domain.transition(s, to_action(step["action"]), now)
        views.append(view(s, now, seed_missions, seed_orders, scenario.get("probeProperty")))
    return views


def seed_json() -> Any:
    # Ida y vuelta por JSON: la misma forma (números, nulos) que lee la app.
    seed = json.loads(json.dumps(to_json(demo_state(T0)), ensure_ascii=False))
    # Conservar la semilla legacy: ambos lectores deben aceptar la ausencia de identidad y fallar cerrado.
    seed.pop("checksPropertyId", None)
    return seed


def dump(scenario: dict[str, Any]) -> str:
    """Un paso por línea: el diff de un cambio de regla queda legible."""
    head = {k: v for k, v in scenario.items() if k != "steps"}
    lines = [json.dumps(step, ensure_ascii=False) for step in scenario["steps"]]
    body = json.dumps(head, ensure_ascii=False, indent=2)[:-2]
    return body + ',\n  "steps": [\n    ' + ",\n    ".join(lines) + "\n  ]\n}\n"


def main(argv: list[str]) -> int:
    check = "--check" in argv
    stale = []
    for path in scenario_files():
        scenario = load(path)
        for step, v in zip(scenario["steps"], run(scenario)):
            step["expect"] = v
        text = dump(scenario)
        if path.read_text(encoding="utf-8") != text:
            stale.append(path.name)
            if not check:
                path.write_text(text, encoding="utf-8")
    seed = json.dumps(seed_json(), ensure_ascii=False, indent=2) + "\n"
    if not SEED_FILE.exists() or SEED_FILE.read_text(encoding="utf-8") != seed:
        stale.append(SEED_FILE.name)
        if not check:
            SEED_FILE.parent.mkdir(parents=True, exist_ok=True)
            SEED_FILE.write_text(seed, encoding="utf-8")
    verb = "desactualizados" if check else "reescritos"
    print(f"{len(stale)} archivos {verb}: {', '.join(stale) or '-'}")
    return 1 if check and stale else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
