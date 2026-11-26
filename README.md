# Habitat Inspection · Unitree G1

Trabajo práctico de **Desarrollo de Aplicaciones I** (UADE, 2C 2026). Interfaz humano-robot (HMI) para que un humanoide **Unitree G1** haga un relevamiento previo de transitabilidad en departamentos: recorre los ambientes, cuenta obstáculos y vuelve al punto seguro **P**, mientras un operador lo supervisa desde el celular.

Integrantes: Santiago Baldassare · Sofía Lappano · Valentino Tomás Ruiz · Martina Souza.

## Cómo está armado

```
 App Android (Compose)  ──REST + WebSocket──▶  Backend (FastAPI)  ──RobotAdapter──▶  Robot
   muestra el estado y                           decide: reglas,            SimulatedRobot (sin física)
   envía intenciones                             estados, alertas,          MuJoCoRobot (G1 en MuJoCo)
   Room = cache sin conexión                     informe, SQLite            UnitreeRobot (G1 real, pendiente)
```

- **La app no decide**: muestra lo que publica el backend y manda intenciones (C01 iniciar … C07 reconocer alerta). Sin backend corre en **modo demo**, con el mismo dominio dentro del teléfono.
- **Alertas críticas fuera de la app**: durante una inspección remota activa, un *foreground service* de tipo `connectedDevice` mantiene el monitoreo y el único WebSocket compartido con la Activity. Usa un aviso silencioso separado de las alertas críticas y se libera al terminar, cancelar, abortar o desconectar. Sin permiso de notificaciones no se prometen alertas del sistema. Un proceso nuevo empieza desconectado, sin restaurar movimiento ni reinicio `START_STICKY`. La verificación independiente incluyó una falla física controlada de MuJoCo después de HOME +27 s, no una certificación de estabilidad natural. Ver [arquitectura, permisos y límites del monitoreo Android](android-app/README.md).
- **El dominio no conoce al robot**: pide al `RobotAdapter` que avance y recibe lo observado. Cambiar el simulador por el G1 real no toca ni el dominio ni la app.

| Carpeta | Qué hay |
|---|---|
| `android-app/` | App Kotlin + Jetpack Compose + Material 3. MVVM, Repository (demo / remoto), Retrofit + Moshi, Room, DataStore |
| `backend/` | API FastAPI, dominio (`habitat/domain.py`), adaptadores de robot, SQLite. Ver [`backend/README.md`](backend/README.md) |
| `launch_g1_nav.py`, `mapa_ocupacion.py`, `planificador.py` | Simulación MuJoCo: caminata (política ONNX), mapa de ocupación por LiDAR, planificador A* |
| `escenarios/` | Departamentos de 2, 3 y 4 ambientes (`escenario.xml`) y sus puntos de recorrido (`ambientes.yaml`) |
| `policy/`, `unitree_g1/` | Política de caminata y modelo del robot |

## Probarlo de punta a punta

1. **Backend con el G1 simulado** (Python 3.11):
   ```bash
   cd backend
   python3 -m venv .venv && .venv/bin/pip install -r requirements-mujoco.txt
   HABITAT_ROBOT=mujoco HABITAT_ESCENARIO=depto_2_ambientes HABITAT_SIM_ENDPOINTS=1 \
     .venv/bin/uvicorn habitat.server:app --host 0.0.0.0 --port 8000
   ```
   Con `HABITAT_VISOR=1` se abre la vista 3D (en macOS: `.venv/bin/mjpython -m uvicorn ...`).
2. **App**: abrir `android-app/` en Android Studio y correrla en un emulador. En la pantalla de conexión, `http://10.0.2.2:8000` (la PC vista desde el emulador) → *Seleccionar y conectar*. Sin backend: *Entrar en modo demo*.

| Escenario | Qué pasa |
|---|---|
| `depto_2_ambientes` | Recorrido completo sin incidentes |
| `depto_3_ambientes` | Piso mojado en la cocina: el robot se cae |
| `depto_4_ambientes` | Living con muchos obstáculos (desfavorable) y cajas que bloquean el pasillo |

## Tests

```bash
cd backend && .venv/bin/python -m pytest -q                      # dominio, API, adaptadores
HABITAT_TEST_MUJOCO=1 .venv/bin/python -m pytest -q -k walks     # el G1 camina un ambiente (lento)
cd android-app && ./gradlew testDebugUnitTest                    # ViewModel, repositorios, dominio
cd android-app && ./gradlew connectedDebugAndroidTest            # Room (con emulador abierto)
```
