"""Contrato de paridad: el dominio Python reproduce lo grabado en `contract/parity/*.json`.

La app corre las mismas escenas contra `HabitatDomain.kt` (`DomainParityFixturesTest`). Si cambia una regla, se
regeneran con `python -m tools.parity_fixtures` y el diff muestra exactamente qué cambió para los dos dominios.
"""
import pytest

from tools import parity_fixtures as pf

SCENARIOS = pf.scenario_files()


def test_there_are_shared_scenarios():
    assert len(SCENARIOS) >= 10


@pytest.mark.parametrize("path", SCENARIOS, ids=lambda p: p.stem)
def test_python_domain_reproduces_committed_fixture(path):
    scenario = pf.load(path)
    actual = pf.run(scenario)
    for i, (step, view) in enumerate(zip(scenario["steps"], actual)):
        if "expect" in step:
            assert view == step["expect"], f"{path.name}: paso {i} ({step['action']['type']} @ {step['at_ms']} ms)"


def test_demo_seed_matches_committed_contract():
    # La app compara `MockData.createDemoState(t0)` con este mismo archivo: así las dos semillas no se separan.
    assert pf.seed_json() == pf.load(pf.SEED_FILE)
