package ar.habitat.model

enum class Screen {
    Properties,
    Plan,
    Mission,
    Alerts,
    History,
}

enum class Command(val code: String, val label: String) {
    C01("C01", "Iniciar inspección"),
    C02("C02", "Pausar inspección"),
    C03("C03", "Reanudar inspección"),
    C04("C04", "Cancelar inspección"),
    C05("C05", "Volver al punto seguro"),
    C06("C06", "Detención operativa"),
    C07("C07", "Reconocer alerta"),
}

enum class OrderStatus(val label: String) {
    Pending("pendiente"),
    Confirmed("confirmada"),
    Rejected("rechazada"),
    NoResponse("sin respuesta"),
}

enum class MissionStatus(val label: String, val isTerminal: Boolean) {
    Running("en curso", false),
    Paused("pausada", false),
    Stuck("trabada", false),
    Returning("regresando", false),
    Completed("completada", true),
    Incomplete("incompleta", true),
    Cancelled("cancelada", true),
    Aborted("abortada", true),
}

enum class Scenario(val label: String, val help: String) {
    Normal("normal", "Completa el recorrido con una secuencia nominal de obstáculos."),
    LowBattery("batería baja", "Durante el primer avance baja la batería y genera una advertencia."),
    Disconnect("desconexión", "Interrumpe el enlace durante el primer tramo y pone a prueba la reconciliación."),
    Blocked("paso bloqueado", "Detiene el avance por un acceso obstruido que debe resolverse."),
    ExcessObstacles("exceso de obstáculos", "Registra seis objetos en un ambiente y produce un resultado desfavorable."),
}

enum class AlertSeverity(val label: String) {
    Warning("advertencia"),
    Critical("crítica"),
}

/** Qué causó la alerta (espejo de `AlertKind` del backend). Las reglas comparan esto, nunca el texto mostrado. */
enum class AlertKind {
    BATTERY_LOW,
    BATTERY_CRITICAL,
    FALL,
    BLOCKED_PATH,
    RETURN_BLOCKED,
    LINK_LOST,
    OBSTACLES,
    STABILIZATION,
    DELAY,
    OTHER,
}

enum class RobotState(val label: String) {
    Ready("listo"),
    Busy("ocupado"),
    Stopped("detenido"),
    Fallen("caído"),
}

enum class TelemetryFreshness(val label: String) {
    Recent("reciente"),
    Stale("datos antiguos"),
    Disconnected("desconectado"),
}

enum class PillTone {
    Success,
    Warning,
    Error,
    Neutral,
}

enum class NextActionTone {
    Ok,
    Info,
    Warning,
    Error,
}

enum class MapStatus {
    Idle,
    Running,
    Paused,
    Error,
    Complete,
}

data class Property(
    val id: String,
    val name: String,
    val address: String,
    val rooms: List<String>,
    val route: List<String> = rooms,
)

data class RoomResult(
    val ids: List<String> = emptyList(),
    val coverage: Float = 0f,
    val blocked: Boolean = false,
    val timeRatio: Float = 1f,
    val stabilizationRequests: Int = 0,
)

data class Mission(
    val id: String,
    val property: Property,
    val scenario: Scenario,
    val status: MissionStatus,
    val rooms: Map<String, RoomResult>,
    val index: Int,
    val startedAtMs: Long,
    val endedAtMs: Long? = null,
    /** Quién la inició (sesión de operador). Null en el historial anterior: Moshi y Room usan este valor. */
    val operator: String? = null,
)

data class CommandArgs(
    val property: Property? = null,
    val confirmed: Boolean = false,
    val presence: Boolean = false,
    val alertId: String? = null,
    /** Quién envía la orden. En demo lo pone el repositorio; conectado, el backend con su sesión (no viaja). */
    val operator: String? = null,
)

data class DomainOrder(
    val id: String,
    val command: Command,
    val status: OrderStatus,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val reason: String = "",
    val effect: String = "",
    val args: CommandArgs = CommandArgs(),
    val interrupted: Boolean = false,
    val missionId: String? = null,
)

data class AlertItem(
    val id: String,
    val text: String,
    val severity: AlertSeverity,
    val acknowledged: Boolean,
    val active: Boolean,
    val occurredAtMs: Long,
    val acknowledgedAtMs: Long? = null,
    val missionId: String? = null,
    /** Los estados anteriores a `kind` no lo traen: Moshi usa este valor por defecto. */
    val kind: AlertKind = AlertKind.OTHER,
)

data class InspectionEvent(
    val id: String,
    val atMs: Long,
    val text: String,
    val missionId: String? = null,
)

data class RoomReportItem(
    val name: String,
    val uniqueIds: List<String>,
    val coverage: Float,
    val blocked: Boolean,
    val verdict: String,
)

/** Obstáculos únicos de un ambiente (null: no hay inspección). */
data class RoomObstacles(val room: String?, val count: Int) {
    val unfavorable: Boolean get() = count >= UNFAVORABLE_OBSTACLES
}

/** Con 6 o más obstáculos únicos en UN ambiente, ese ambiente es desfavorable (espejo de `domain.py`). */
const val UNFAVORABLE_OBSTACLES = 6

data class MissionReportResult(
    val rooms: List<RoomReportItem>,
    val progress: Int,
    val totalObstacles: Int,
    val verdict: String,
    val favorable: Boolean,
)

data class LogLine(
    val atMs: Long,
    val text: String,
)

data class NextAction(
    val tone: NextActionTone,
    val title: String,
    val body: String,
)

data class PendingDialog(
    val command: Command,
    val args: CommandArgs = CommandArgs(),
)

data class DomainState(
    val properties: List<Property> = emptyList(),
    val missions: List<Mission> = emptyList(),
    val orders: List<DomainOrder> = emptyList(),
    val alerts: List<AlertItem> = emptyList(),
    val events: List<InspectionEvent> = emptyList(),
    val robot: RobotState = RobotState.Ready,
    val battery: Int = 100,
    val link: Boolean = true,
    val lastUpdateMs: Long = System.currentTimeMillis(),
    val movement: Boolean = false,
    val location: String = "P",
    var checks: Boolean = false,
    val checksPropertyId: String? = null,
    val reconciled: Boolean = true,
    val returnPossible: Boolean = true,
    val scenario: Scenario = Scenario.Normal,
    val scenarioFired: Boolean = false,
    val rejectNext: Boolean = false,
    val warning: String = "",
    val sequence: Int = 0,
    val nextStepMs: Long = System.currentTimeMillis() + 1000L,
    /** Ambientes del plano cargado (los publica el backend según el robot); null = sin plano, vale cualquiera. */
    val availableRooms: List<String>? = null,
) {
    init {
        // Cachés anteriores solo guardaban un booleano global: no prueban qué vivienda se comprobó.
        if (checksPropertyId.isNullOrBlank() || properties.none { it.id == checksPropertyId }) checks = false
    }
}
