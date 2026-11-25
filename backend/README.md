# Habitat Inspection · backend

API (FastAPI) que decide el estado de la inspección y expone la telemetría a la app Android. La app solo muestra el estado y envía intenciones; las reglas (habilitación de comandos C01–C07, estados de inspección y de orden, alertas, conteo de obstáculos, informe) viven en `habitat/domain.py`.

## Ejecutar

```bash
cd backend
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt        # robot simulado
.venv/bin/pip install -r requirements-mujoco.txt                          # + G1 en MuJoCo
.venv/bin/uvicorn habitat.server:app --host 0.0.0.0 --port 8000
```

- Emulador Android: la app usa `http://10.0.2.2:8000` (la PC vista desde el emulador). Teléfono real: `http://<IP de la PC en la red local>:8000`.
- Documentación interactiva: http://localhost:8000/docs
- Tests: `.venv/bin/python -m pytest -q`

| Variable | Valor por defecto | Qué hace |
|---|---|---|
| `HABITAT_DB` | `backend/data/habitat.db` | Archivo SQLite |
| `HABITAT_ROBOT` | `simulado` | `mujoco` para el G1 en MuJoCo |
| `HABITAT_ESCENARIO` | `depto_2_ambientes` | Departamento a cargar (con `mujoco`) |
| `HABITAT_VISOR` | apagado | `1` abre la vista 3D (macOS: lanzar con `mjpython -m uvicorn`) |
| `HABITAT_SIM_ENDPOINTS` | apagado | `1` habilita las acciones del «Simulador de pruebas» (caída, cortar enlace, batería…). Apagadas, la app esconde el panel |
| `HABITAT_CORS_ORIGINS` | ninguno | Orígenes web permitidos, separados por coma. La app Android no los necesita |

## API

| | |
|---|---|
| `GET /api/health` | servicio, adaptador de robot y si las acciones de prueba están habilitadas |
| `GET /api/state` | instantánea completa `{serverNowMs, robotAdapter, testActions, state}` |
| `POST /api/actions` | `{type, ...}`: `SendCommand`, `SetChecks`, `SetScenario`, `SaveProperty`, `Recover` y, de prueba, `SetNetwork`, `SetBattery`, `SimulateFall`, `BlockPath`, `ResolveCause`, `SetTimeRatio`, `RequestStabilization`, `RejectNext` |
| `GET /api/missions/{id}/report` | informe por ambiente y resultado |
| `GET /api/missions/{id}/log` | registro horario |
| `WS /ws/telemetry` | instantánea cada 500 ms |

## Estructura

- `habitat/models.py`: modelos y JSON (camelCase; espejan `HabitatModels.kt` de la app).
- `habitat/domain.py`: reglas y máquina de estados.
- `habitat/robot.py`: puerto `RobotAdapter` (`advance`, `sync`, `incident`, `returned`, `available_rooms`) y `SimulatedRobot`.
- `habitat/mujoco_robot.py`: `MuJoCoRobot`, el G1 caminando en MuJoCo (cobertura por puntos alcanzados, obstáculos por LiDAR, caída y paso bloqueado como incidentes).
- `habitat/store.py`: SQLite (solo conteos y metadatos; formato versionado con `schemaVersion`).
- `habitat/server.py`: REST + WebSocket.

## Decisiones

- **Antigüedad del dato**: la app la mide con el reloj del servidor. Si el backend cae o la red se corta, dejan de llegar instantáneas y la app pasa a «datos antiguos» (3 s) y «desconectado» (10 s).
- **Reinicio con una inspección viva**: se aborta (sin garantía sobre el robot) y hay que recuperar el robot.
- **Seguro por defecto**: acciones de prueba y CORS apagados salvo que se habiliten por variable de entorno.
- **Ambientes del plano**: el robot publica los ambientes del escenario (`state.availableRooms`); C01 no arranca con ambientes que no existen.
- La app Android lleva `usesCleartextTraffic` por el http local: restringirlo o usar https antes de producción.
