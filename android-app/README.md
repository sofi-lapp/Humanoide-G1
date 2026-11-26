# Android: monitoreo durante una inspección

## Una sesión, dos superficies

`InspectionConnection` (capa `data/repository`, creada por `AppContainer`) tiene vida de proceso y concentra el repositorio activo, la sesión de operador, la deduplicación de alertas críticas y el pedido de monitoreo. `HabitatViewModel` se crea con `viewModels { HabitatViewModel.Factory }` y `SavedStateHandle`: solo observa la conexión y guarda estado de UI (pantalla, selección). Destruir o recrear la Activity o el ViewModel no cierra el repositorio, no abre otra sesión y no reinicia la deduplicación de alertas. El servicio consulta la conexión, nunca al ViewModel.

Política de restauración: con el proceso vivo, la pantalla y la selección se restauran con `SavedStateHandle` y la conexión sigue abierta. Si Android mata el proceso, la pantalla y la selección guardadas se leen, pero la conexión arranca cerrada: no se reabre sola ni se restaura movimiento, y al conectar se vuelve a Propiedades.

Una inspección remota no terminal activa `InspectionMonitoringService`. Pausa, regreso, bloqueo y pérdida de enlace mantienen el monitoreo. Completar, cancelar, abortar o desconectar lo liberan. El servicio solo mantiene la prioridad de ejecución del proceso y su notificación, nunca envía comandos ni abre conexiones. El repositorio sigue siendo responsable del WebSocket y la reconexión de transporte. Reconectar no reanuda movimiento. El watchdog y las restricciones de seguridad del backend no cambian.

Un proceso nuevo empieza desconectado, aunque haya una URL guardada. El servicio devuelve `START_NOT_STICKY`: Android no recibe una solicitud de reinicio automático. Si muere solamente la instancia del servicio y el proceso sigue vivo, `onDestroy` libera el pedido asociado. No inicia nada desde ese callback: un snapshot posterior que todavía requiera monitoreo puede volver a solicitarlo. Cada pedido tiene un identificador para ignorar callbacks tardíos de una inspección anterior. Un estado terminal nunca solicita un reinicio. Task Manager Stop termina el proceso sin garantizar callbacks, y un proceso nuevo no restaura la sesión. Ni el servicio ni una notificación pueden restaurar movimiento. La pérdida del proceso sigue dependiendo del watchdog del backend para detener el robot. Un servicio en primer plano no garantiza supervivencia ante cierre del usuario, fallas del proceso, Doze o restricciones particulares del fabricante. No se solicita wake lock.

## Android 34 y notificaciones

El proyecto compila y apunta a SDK 34, con mínimo 26. El robot es un dispositivo externo conectado por red, por eso se usa `connectedDevice`, no `dataSync` ni un servicio de ubicación. El manifest declara:

- `FOREGROUND_SERVICE` y `FOREGROUND_SERVICE_CONNECTED_DEVICE`.
- `CHANGE_NETWORK_STATE`, permiso normal que satisface el prerrequisito de red documentado de `connectedDevice`. No se cambia la configuración de red. `INTERNET` solo no satisface ese prerrequisito.
- El permiso existente `POST_NOTIFICATIONS`, sin nuevos permisos de ejecución.

El servicio se inicia cuando llega el estado de inspección activa y promueve inmediatamente su notificación. Si Android rechaza la solicitud de inicio, la interfaz avisa que se debe mantener visible y detener de forma segura. Un error de ejecución capturable durante la promoción asíncrona libera el pedido, detiene esa instancia y se transmite al ViewModel en el próximo snapshot activo para mostrar el mismo aviso. Solo otro snapshot activo puede reintentar. Esto no intercepta una muerte del proceso ni errores fatales o timeouts que Android entregue fuera de esa llamada. Se debe iniciar la inspección con la Activity visible: las restricciones de inicio de servicios desde segundo plano siguen vigentes.

El canal `inspection_monitoring` es silencioso, de importancia baja, con texto genérico sin dirección, operador ni propiedad. Tocarlo vuelve a la app. Es distinto del canal existente de alertas críticas, que sigue abriendo Alertas. Negar notificaciones no impide un foreground service, pero puede ocultar sus avisos del panel y las alertas críticas no se publican. El monitoreo no sustituye el permiso ni una parada física.

### Referencias oficiales

- [Tipo connectedDevice y prerrequisitos](https://developer.android.com/develop/background-work/services/fgs/service-types#connected-device)
- [Inicio y promoción de un foreground service](https://developer.android.com/develop/background-work/services/fgs/launch)
- [Restricciones de inicio desde segundo plano](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)
- [Permiso de notificaciones y servicios](https://developer.android.com/develop/ui/views/notifications/notification-permission)
- [Contrato START_NOT_STICKY](https://developer.android.com/reference/android/app/Service#START_NOT_STICKY)
- [Cierre iniciado por el usuario en Task Manager](https://developer.android.com/develop/background-work/services/fgs/handle-user-stopping)

Límite de fuentes: estas referencias identifican los contratos oficiales usados para el diseño. No se recuperaron páginas oficiales en vivo en esta ejecución. El manifest y la promoción `connectedDevice` sí se compilaron para SDK 34 y se ejecutaron en el emulador API 35. Esto no verifica políticas de publicación ni todos los fabricantes.

## Límite de aceptación R4

Los tests JVM protegen propiedad única, deduplicación, todos los estados activos y terminales, desconexión, pérdida de enlace sin reanudación y un proceso nuevo desconectado. También reproducen la destrucción exclusiva del servicio, los reintentos tras fallas de inicio o promoción, la deduplicación de pedidos y el rechazo de callbacks viejos. No prueban ejecución Android.

En Parkalo_Pixel_8_API_35 se observó servicio conectado y enlace vivo después de HOME +25 s con una inspección pausada, continuidad tras recrear la Activity, ejecución con notificaciones deshabilitadas por AppOps y limpieza al cancelar/desconectar.

La verificación independiente cerró el caso de alerta tardía: [`independent-results.json`](../odd/evidence/background-monitoring/independent-results.json) registra una fuerza controlada de MuJoCo mediante `xfrc_applied`, iniciada a HOME +27,276 s, con enlace vivo y un WebSocket. El torso pasó de 0,827 m y vertical a 0,231 m e invertido parcialmente, el adaptador informó `Fallen`, y la misión pasó de `Paused` a `Aborted` sin movimiento automático. Se observaron notificación crítica, navegación al tocarla y limpieza del servicio. Las capturas `independent-home25.png`, `independent-critical.png` e `independent-alerts-tap.png` acompañan esa evidencia.

Es una **falla física controlada**, no una certificación de estabilidad natural del robot. El harness independiente no forma parte del código de producción y no se sustituyó el incidente físico por una acción de dominio `SimulateFall`. La corrección posterior del acuse de destrucción del servicio tiene evidencia determinista RED/GREEN, pero requiere el nuevo spotcheck Android independiente antes del cierre del padre. No se ejecutó emulador en esa etapa. Las capturas sin retoque, dumps y evidencia de ciclo de vida están en `odd/evidence/background-monitoring/`.
