package ar.habitat.domain

import ar.habitat.model.*
import java.text.Normalizer
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

sealed interface DomainAction {
    data class SendCommand(val command: Command, val args: CommandArgs = CommandArgs()) : DomainAction
    data object Tick : DomainAction
    data class SetChecks(val value: Boolean, val propertyId: String? = null) : DomainAction
    data class SetScenario(val value: Scenario) : DomainAction
    data class SaveProperty(val property: Property) : DomainAction
    data class SetNetwork(val online: Boolean) : DomainAction
    data class SetBattery(val value: Int) : DomainAction
    data object SimulateFall : DomainAction
    data class Recover(val presence: Boolean) : DomainAction
    data object BlockPath : DomainAction
    data object ResolveCause : DomainAction
    /** El operador despejó el paso en el lugar (acción real, no de prueba). Igual que `ClearPath` del backend. */
    data class ClearPath(val presence: Boolean) : DomainAction
    data class SetTimeRatio(val value: Float) : DomainAction
    data object RequestStabilization : DomainAction
    data object RejectNext : DomainAction
}

object HabitatDomain {
    private val esLocale = Locale("es", "AR")
    private val BATTERY_KINDS = setOf(AlertKind.BATTERY_LOW, AlertKind.BATTERY_CRITICAL)

    // Alertas cuya causa no se resuelve en el lugar (batería, enlace): «Resolver causa» no las apaga.
    private val CAUSE_OUTSIDE_SITE = BATTERY_KINDS + AlertKind.LINK_LOST

    fun activeMission(state: DomainState): Mission? =
        state.missions.find { !it.status.isTerminal }

    fun freshness(state: DomainState, nowMs: Long): TelemetryFreshness {
        val ageSec = (nowMs - state.lastUpdateMs) / 1000.0
        return when {
            ageSec >= 10.0 -> TelemetryFreshness.Disconnected
            ageSec >= 3.0 -> TelemetryFreshness.Stale
            else -> TelemetryFreshness.Recent
        }
    }

    /** Nombre comparable: sin tildes, en minúsculas y con espacios simples. Igual que `normalize_room` del backend. */
    fun normalizeRoom(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFKD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(esLocale)
            .trim()
            .split(Regex("\\s+"))
            .joinToString(" ")

    /** Ambientes del recorrido que no existen en el plano cargado (vacío si no hay plano). */
    fun missingRooms(state: DomainState, property: Property): List<String> {
        val available = state.availableRooms ?: return emptyList()
        val known = available.mapTo(HashSet(), ::normalizeRoom)
        return property.route.filter { normalizeRoom(it) !in known }
    }

    private fun stuckByPath(state: DomainState): Boolean {
        val active = activeMission(state) ?: return false
        return active.status == MissionStatus.Stuck && active.rooms.values.any { it.blocked || it.timeRatio > 2f }
    }

    /** Por qué el operador no puede confirmar que despejó el paso ("" si puede). Igual que `clear_path_reason`. */
    fun clearPathReason(state: DomainState, presence: Boolean): String = when {
        !stuckByPath(state) -> "Solo se confirma con la inspección trabada por un paso bloqueado o una demora."
        !presence -> "Confirmá que estás en el lugar y que el paso quedó libre."
        else -> ""
    }

    /** Por qué el dominio ignoraría esta intención ("" si la acepta). Igual que `rejection_reason` del backend. */
    fun rejectionReason(state: DomainState, action: DomainAction, nowMs: Long): String {
        val busy = activeMission(state) != null || state.orders.any { it.status == OrderStatus.Pending }
        return when (action) {
            is DomainAction.SendCommand -> disabledReason(state, action.command, nowMs, action.args)
            is DomainAction.ClearPath -> clearPathReason(state, action.presence)
            is DomainAction.SaveProperty ->
                if (busy) "No se pueden editar propiedades durante una inspección o con una orden pendiente."
                else propertySaveReason(state, action.property)
            is DomainAction.SetChecks -> when {
                busy -> "No se pueden cambiar las comprobaciones durante una inspección o con una orden pendiente."
                action.value && state.properties.none { it.id == action.propertyId } -> "Seleccioná una vivienda válida para las comprobaciones."
                else -> ""
            }
            is DomainAction.SetScenario -> if (busy) "El escenario se elige antes de iniciar la inspección." else ""
            else -> ""
        }
    }

    val supportedRooms = listOf("Living", "Cocina", "Dormitorio", "Baño", "Comedor", "Escritorio", "Lavadero", "Balcón", "Pasillo", "Vestidor", "Hall", "Patio", "Acceso", "Entrepiso")

    fun propertySaveReason(state: DomainState, property: Property): String {
        val invalid = validateProperty(property)
        if (invalid.isNotBlank()) return invalid
        val known = (state.availableRooms ?: supportedRooms).map(::normalizeRoom).toSet()
        return if (property.rooms.any { normalizeRoom(it) !in known }) "Elegí ambientes disponibles en el plano." else ""
    }

    fun validateProperty(property: Property): String {
        val trimmedName = property.name.trim()
        if (property.id.isBlank() || trimmedName.length < 3 || trimmedName.length > 60) {
            return "Nombre obligatorio de 3–60 caracteres."
        }
        val trimmedAddress = property.address.trim()
        if (trimmedAddress.length < 5 || trimmedAddress.length > 120) {
            return "Dirección obligatoria de 5–120 caracteres."
        }
        val normalizedNames = property.rooms.map(::normalizeRoom)
        if (
            normalizedNames.isEmpty() ||
            normalizedNames.size > 10 ||
            normalizedNames.any { it.isBlank() || it.length > 60 } ||
            normalizedNames.toSet().size != normalizedNames.size
        ) {
            return "Debe haber 1–10 ambientes con nombres únicos (hasta 60 caracteres)."
        }
        if (
            property.route.size != property.rooms.size ||
            property.route.toSet().size != property.rooms.size ||
            property.route.any { it !in property.rooms }
        ) {
            return "El recorrido debe incluir cada ambiente exactamente una vez."
        }
        return ""
    }

    fun roomVerdict(room: RoomResult): String = when {
        room.ids.toSet().size >= UNFAVORABLE_OBSTACLES -> "desfavorable"
        room.blocked -> "intervención por paso bloqueado"
        room.coverage == 0f -> "no evaluado"
        room.coverage < 1f -> "evaluación parcial"
        else -> "dentro del umbral"
    }

    fun computeReport(mission: Mission): MissionReportResult {
        val items = mission.rooms.entries.map { (name, room) ->
            val unique = room.ids.distinct()
            RoomReportItem(
                name = name,
                uniqueIds = unique,
                coverage = room.coverage,
                blocked = room.blocked,
                verdict = roomVerdict(room),
            )
        }
        val progress = if (items.isEmpty()) 0 else {
            ((items.sumOf { it.coverage.toDouble() } / items.size) * 100.0).roundToInt()
        }
        val verdict = when {
            items.any { it.uniqueIds.size >= UNFAVORABLE_OBSTACLES } -> "desfavorable"
            items.any { it.blocked } -> "requiere intervención"
            mission.status != MissionStatus.Completed || items.isEmpty() ||
                mission.rooms.keys != mission.property.rooms.toSet() ||
                items.any { it.coverage != 1f } -> "sin dictamen global: evaluación pendiente"
            else -> "dentro del umbral"
        }
        val favorable = verdict == "dentro del umbral"
        return MissionReportResult(
            rooms = items,
            progress = progress,
            totalObstacles = items.sumOf { it.uniqueIds.size },
            verdict = verdict,
            favorable = favorable,
        )
    }

    /**
     * Obstáculos que muestra la tarjeta «Objetos en el ambiente». La regla es por ambiente (peor ambiente, nunca la
     * suma): mientras el robot recorre, el ambiente actual; en el regreso o con la inspección terminada, el peor.
     */
    fun roomObstacles(mission: Mission?): RoomObstacles {
        if (mission == null) return RoomObstacles(null, 0)
        val current = mission.property.route.getOrNull(mission.index)
        val inspecting = !mission.status.isTerminal && mission.status != MissionStatus.Returning
        if (inspecting && current != null) {
            return RoomObstacles(current, mission.rooms[current]?.ids?.distinct()?.size ?: 0)
        }
        val worst = mission.rooms.maxByOrNull { it.value.ids.distinct().size } ?: return RoomObstacles(null, 0)
        return RoomObstacles(worst.key, worst.value.ids.distinct().size)
    }

    fun missionLog(state: DomainState, mission: Mission): List<LogLine> {
        val orderLines = state.orders
            .filter { it.missionId == mission.id }
            .map { order ->
                val suffix = if (order.reason.isNotBlank()) " (${order.reason})" else ""
                LogLine(
                    atMs = order.createdAtMs,
                    text = "Orden enviada: ${order.command.label} → ${order.status.label}$suffix",
                )
            }
        val orderEventRegex = Regex("^o-\\d+:")
        val eventLines = state.events
            .filter { it.missionId == mission.id && !orderEventRegex.containsMatchIn(it.text) }
            .map { LogLine(atMs = it.atMs, text = it.text) }
        return (orderLines + eventLines).sortedBy { it.atMs }
    }

    fun disabledReason(
        state: DomainState,
        command: Command,
        nowMs: Long,
        args: CommandArgs = CommandArgs(),
    ): String {
        val active = activeMission(state)
        if (command == Command.C07) {
            val alert = state.alerts.find { it.id == args.alertId }
                ?: return "Seleccioná una alerta existente."
            if (alert.acknowledged) return "Alerta ya reconocida; la causa puede seguir activa."
            if (alert.severity == AlertSeverity.Critical && !args.presence) {
                return "Requiere comprobación presencial explícita."
            }
            return ""
        }
        if (!state.link || freshness(state, nowMs) != TelemetryFreshness.Recent) {
            return if (command == Command.C06) {
                "Sin garantía de detención: sin enlace reciente. Acudí al lugar y usá medios físicos."
            } else {
                "Requiere enlace y telemetría reciente."
            }
        }
        // La detención nunca espera a otra orden: es la salida ante un riesgo (misma regla que el backend).
        if (command != Command.C06 && state.orders.any { it.command != Command.C07 && it.status == OrderStatus.Pending }) {
            return "Otra orden remota está pendiente de respuesta."
        }
        if (command in setOf(Command.C04, Command.C05, Command.C06) && !args.confirmed) {
            return "Requiere confirmación explícita antes del envío."
        }
        if (command == Command.C01) {
            if (active != null) return "Ya hay una inspección activa (también pausada, trabada o regresando)."
            if (state.robot != RobotState.Ready || state.alerts.any { it.active && it.severity == AlertSeverity.Critical }) {
                return "Robot no listo o falla crítica activa."
            }
            if (state.battery <= 10) return "Batería crítica: debe superar 10 %."
            if (!state.checks || state.checksPropertyId.isNullOrBlank() || state.checksPropertyId != args.property?.id) {
                return "Completá las comprobaciones previas explícitas."
            }
            val property = args.property
            val invalid = validateProperty(property)
            if (invalid.isNotBlank()) return invalid
            val missing = missingRooms(state, property)
            // Se avisa antes de mover el robot: a un ambiente que no existe no hay cómo llegar.
            if (missing.isNotEmpty()) {
                return "No existen en el plano cargado: ${missing.joinToString(", ")}. Editá la propiedad con ambientes del plano."
            }
            return ""
        }
        if (command == Command.C06) {
            return if (active != null || state.robot == RobotState.Fallen) "" else {
                "No hay inspección ni robot caído para detener."
            }
        }
        if (active == null) return "No hay inspección activa; una inspección terminada no se reanuda."
        if (command == Command.C02) {
            return if (active.status == MissionStatus.Running) "" else "Solo se pausa una inspección en curso."
        }
        if (command == Command.C03) {
            if (active.status != MissionStatus.Paused && active.status != MissionStatus.Stuck) {
                return "Solo se reanuda una inspección pausada o trabada."
            }
            if (state.battery <= 10) return "Batería crítica: debe superar 10 %."
            val hasBlockingAlert = state.alerts.any {
                it.active && it.missionId == active.id && it.kind != AlertKind.BATTERY_LOW
            }
            val hasBlockedRoom = active.rooms.values.any { it.blocked || it.timeRatio > 2f }
            if (hasBlockingAlert || hasBlockedRoom) {
                return "Resolvé la causa; reconocer no basta."
            }
            return ""
        }
        if (active.status !in setOf(MissionStatus.Running, MissionStatus.Paused, MissionStatus.Stuck)) {
            return "No disponible durante el regreso."
        }
        if (command == Command.C05 && !state.returnPossible) {
            return "Trayecto de regreso no disponible."
        }
        return ""
    }

    fun deriveNextAction(
        state: DomainState,
        latest: Mission?,
        fresh: TelemetryFreshness,
        telemetryAgeMs: Long,
        lastOrder: DomainOrder?,
        activeRoom: RoomResult?,
    ): NextAction {
        val age = (telemetryAgeMs / 1000.0).roundToInt()
        if (state.robot == RobotState.Fallen) {
            return NextAction(
                NextActionTone.Error,
                "El robot sufrió una caída",
                "La inspección se abortó. Acudí al lugar, verificá personas y equipo y recién después usá «Recuperar solo el robot».",
            )
        }
        if (state.robot == RobotState.Stopped) {
            return NextAction(
                NextActionTone.Error,
                "Robot detenido",
                "La detención operativa abortó la inspección. Verificá el lugar antes de recuperar el robot.",
            )
        }
        if (!state.link || fresh == TelemetryFreshness.Disconnected) {
            return NextAction(
                NextActionTone.Error,
                "Robot desconectado",
                "Último dato hace $age s. Los valores no están confirmados y no podés enviar órdenes. Sin garantía de detención: acudí al lugar.",
            )
        }
        if (fresh == TelemetryFreshness.Stale) {
            return NextAction(
                NextActionTone.Warning,
                "Datos antiguos",
                "Último dato hace $age s. Esperá a que se actualicen; mientras tanto las órdenes quedan inhibidas.",
            )
        }
        if (lastOrder?.status == OrderStatus.Pending) {
            return NextAction(
                NextActionTone.Info,
                "Orden enviada: ${lastOrder.command.label}",
                "Esperando respuesta del robot (hasta 5 s). Enviarla no significa que ya se ejecutó.",
            )
        }
        if (latest?.status == MissionStatus.Stuck) {
            return if (activeRoom?.blocked == true) {
                NextAction(
                    NextActionTone.Warning,
                    "Paso bloqueado: el robot está detenido",
                    "Despejá el paso en el lugar y tocá Reanudar, o decidí Volver al punto seguro o Cancelar.",
                )
            } else if (activeRoom != null && activeRoom.timeRatio > 2f) {
                NextAction(
                    NextActionTone.Warning,
                    "Avance demorado: el robot está detenido",
                    "El tramo tarda más del doble de lo previsto. Revisá el lugar y reanudá, volvé al punto seguro o cancelá.",
                )
            } else {
                NextAction(
                    NextActionTone.Info,
                    "Causa despejada: el robot sigue detenido",
                    "Verificá que sea seguro y tocá «Reanudar» para continuar. El robot no se mueve hasta que envíes esa orden.",
                )
            }
        }
        if (
            lastOrder != null &&
            lastOrder.status in setOf(OrderStatus.Rejected, OrderStatus.NoResponse) &&
            latest != null && !latest.status.isTerminal
        ) {
            val body = if (lastOrder.status == OrderStatus.NoResponse) {
                "No se pudo confirmar la ejecución de la orden. Revisá el estado del robot antes de volver a intentar; no se reenvía automáticamente."
            } else {
                "La orden no se ejecutó. Revisá el estado del robot antes de volver a intentar."
            }
            return NextAction(
                NextActionTone.Warning,
                "${lastOrder.command.label}: ${lastOrder.status.label}",
                body,
            )
        }
        if (latest?.status == MissionStatus.Paused) {
            return NextAction(
                NextActionTone.Info,
                "Inspección en pausa",
                "El progreso se conserva. Tocá Reanudar para continuar o Volver al punto seguro.",
            )
        }
        if (latest != null && !latest.status.isTerminal) {
            if (state.battery <= 10) {
                return NextAction(
                    NextActionTone.Error,
                    "Batería crítica (${state.battery} %)",
                    "No se puede iniciar ni reanudar. Volvé al punto seguro si el trayecto lo permite.",
                )
            }
            if (state.battery <= 20) {
                return NextAction(
                    NextActionTone.Warning,
                    "Batería baja (${state.battery} %)",
                    "Conviene volver al punto seguro antes de que se agote.",
                )
            }
        }
        if (latest?.status == MissionStatus.Returning) {
            return NextAction(NextActionTone.Info, "Volviendo al punto seguro", "No necesitás intervenir.")
        }
        if (latest?.status == MissionStatus.Running) {
            val loc = state.location.ifBlank {
                latest.property.route.getOrElse(latest.index) { "P" }
            }
            return NextAction(
                NextActionTone.Ok,
                "Inspeccionando: $loc",
                "No necesitás intervenir. Si hace falta, podés pausar o volver al punto seguro.",
            )
        }
        if (latest?.status == MissionStatus.Completed) {
            return NextAction(
                NextActionTone.Ok,
                "Inspección completada",
                "El robot volvió al punto seguro. Revisá el informe por ambiente.",
            )
        }
        if (latest?.status == MissionStatus.Incomplete) {
            return NextAction(
                NextActionTone.Warning,
                "Inspección incompleta",
                "El robot está en el punto seguro. Los ambientes sin evaluar figuran en el informe.",
            )
        }
        if (latest?.status == MissionStatus.Cancelled) {
            return NextAction(
                NextActionTone.Info,
                "Inspección cancelada",
                "Se conserva lo evaluado. Podés iniciar una nueva inspección desde Propiedades.",
            )
        }
        return NextAction(
            NextActionTone.Error,
            "Inspección abortada",
            "Revisá el informe y el estado del robot antes de iniciar una nueva inspección.",
        )
    }

    fun transition(input: DomainState, action: DomainAction, nowMs: Long): DomainState {
        var s = input

        fun nextId(prefix: String): String {
            val nextSeq = s.sequence + 1
            s = s.copy(sequence = nextSeq)
            return "$prefix-$nextSeq"
        }

        fun addEvent(text: String, missionId: String? = activeMission(s)?.id) {
            val eventId = nextId("e")
            s = s.copy(events = s.events + InspectionEvent(eventId, nowMs, text, missionId))
        }

        fun addAlert(text: String, severity: AlertSeverity, kind: AlertKind) {
            val missionId = activeMission(s)?.id
            if (s.alerts.any { it.active && it.text == text && it.missionId == missionId }) return
            val alertId = nextId("a")
            s = s.copy(
                alerts = s.alerts + AlertItem(
                    id = alertId,
                    text = text,
                    severity = severity,
                    acknowledged = false,
                    active = true,
                    occurredAtMs = nowMs,
                    missionId = missionId,
                    kind = kind,
                ),
            )
            addEvent(text, missionId)
        }

        fun updateActiveMission(transform: (Mission) -> Mission) {
            val active = activeMission(s) ?: return
            s = s.copy(missions = s.missions.map { if (it.id == active.id) transform(it) else it })
        }

        fun finishMission(status: MissionStatus) {
            val active = activeMission(s)
            if (active != null) {
                updateActiveMission { it.copy(status = status, endedAtMs = nowMs) }
                addEvent("Inspección ${status.label}; se conserva la evidencia real.", active.id)
            }
            s = s.copy(
                movement = false,
                checks = false,
                robot = if (status == MissionStatus.Aborted) RobotState.Stopped else RobotState.Ready,
            )
        }

        fun setBatteryLevel(value: Int) {
            val clamped = value.coerceIn(0, 100)
            s = s.copy(battery = clamped)
            if (clamped <= 20) {
                addAlert(
                    text = if (clamped <= 10) "Batería crítica (≤10 %)" else "Batería baja (≤20 %): regreso disponible",
                    severity = if (clamped <= 10) AlertSeverity.Critical else AlertSeverity.Warning,
                    kind = if (clamped <= 10) AlertKind.BATTERY_CRITICAL else AlertKind.BATTERY_LOW,
                )
            }
            if (clamped == 0) finishMission(MissionStatus.Aborted)
            if (clamped > 20) {
                s = s.copy(alerts = s.alerts.map { if (it.kind in BATTERY_KINDS) it.copy(active = false) else it })
            } else if (clamped > 10) {
                s = s.copy(alerts = s.alerts.map { if (it.kind == AlertKind.BATTERY_CRITICAL) it.copy(active = false) else it })
            }
        }

        fun triggerBlock() {
            val active = activeMission(s) ?: return
            if (active.status == MissionStatus.Returning) {
                // Ya no hay ambiente que trabar ni comando que lo destrabe: se cierra con lo recorrido y el robot
                // queda detenido fuera de P hasta la recuperación presencial (misma regla que el backend).
                addAlert(
                    "Regreso bloqueado: el robot quedó fuera del punto seguro. Retiralo presencialmente",
                    AlertSeverity.Critical,
                    AlertKind.RETURN_BLOCKED,
                )
                finishMission(MissionStatus.Incomplete)
                s = s.copy(robot = RobotState.Stopped, location = "Fuera del punto seguro")
                return
            }
            val roomName = active.property.route.getOrNull(active.index) ?: return
            val room = active.rooms[roomName] ?: return
            updateActiveMission { mission ->
                mission.copy(
                    status = MissionStatus.Stuck,
                    rooms = mission.rooms + (roomName to room.copy(blocked = true)),
                )
            }
            s = s.copy(movement = false)
            addAlert("Paso bloqueado: requiere intervención independiente del conteo", AlertSeverity.Warning, AlertKind.BLOCKED_PATH)
        }

        fun acceptOrder(orderId: String): DomainOrder? {
            val order = s.orders.find { it.id == orderId } ?: return null
            val active = activeMission(s)
            var assignedMissionId = active?.id
            when (order.command) {
                Command.C01 -> {
                    val prop = order.args.property ?: return order
                    val missionId = nextId("m")
                    val roomMap = linkedMapOf<String, RoomResult>().apply {
                        prop.rooms.forEach { put(it, RoomResult()) }
                    }
                    val newMission = Mission(
                        id = missionId,
                        property = prop,
                        scenario = s.scenario,
                        status = MissionStatus.Running,
                        rooms = roomMap,
                        index = 0,
                        startedAtMs = nowMs,
                        operator = order.args.operator,
                    )
                    assignedMissionId = missionId
                    s = s.copy(
                        missions = s.missions + newMission,
                        robot = RobotState.Busy,
                        movement = false,
                        scenarioFired = false,
                        checks = false,
                        nextStepMs = nowMs + 1000L,
                    )
                }
                Command.C02 -> {
                    if (active != null) {
                        updateActiveMission { it.copy(status = MissionStatus.Paused) }
                        s = s.copy(movement = false)
                    }
                }
                Command.C03 -> {
                    if (active != null) {
                        updateActiveMission { it.copy(status = MissionStatus.Running) }
                        s = s.copy(movement = false, nextStepMs = nowMs + 1000L)
                    }
                }
                Command.C04 -> finishMission(MissionStatus.Cancelled)
                Command.C05 -> {
                    if (active != null) {
                        updateActiveMission { it.copy(status = MissionStatus.Returning) }
                        s = s.copy(movement = false, nextStepMs = nowMs + 2000L)
                    }
                }
                Command.C06 -> finishMission(MissionStatus.Aborted)
                Command.C07 -> {
                    val alert = s.alerts.find { it.id == order.args.alertId }
                    if (alert != null) {
                        assignedMissionId = alert.missionId
                        s = s.copy(
                            alerts = s.alerts.map {
                                if (it.id == alert.id) it.copy(acknowledged = true, acknowledgedAtMs = nowMs) else it
                            },
                        )
                        addEvent(
                            "${alert.id}: alerta reconocida localmente; causa ${if (alert.active) "activa" else "resuelta"}.",
                            alert.missionId,
                        )
                    }
                }
            }
            val updatedOrder = order.copy(missionId = assignedMissionId)
            s = s.copy(orders = s.orders.map { if (it.id == orderId) updatedOrder else it })
            return updatedOrder
        }

        when (action) {
            is DomainAction.SendCommand -> {
                val reason = disabledReason(s, action.command, nowMs, action.args)
                if (reason.isNotBlank()) return s
                val isLocal = action.command == Command.C07
                val orderId = nextId("o")
                val order = DomainOrder(
                    id = orderId,
                    command = action.command,
                    status = if (isLocal) OrderStatus.Confirmed else OrderStatus.Pending,
                    createdAtMs = nowMs,
                    updatedAtMs = nowMs,
                    reason = "",
                    effect = if (isLocal) "reconocimiento local; causa sin resolver" else "sin aceptación",
                    args = action.args,
                    missionId = activeMission(s)?.id,
                )
                s = s.copy(orders = s.orders + order)
                addEvent("$orderId ${action.command.code}: ${order.status.label}")
                if (isLocal) acceptOrder(orderId)
            }

            is DomainAction.SetChecks -> {
                if (activeMission(s) == null && s.orders.none { it.status == OrderStatus.Pending }) {
                    val validId = s.properties.firstOrNull { it.id == action.propertyId }?.id
                    s = s.copy(checks = action.value && validId != null, checksPropertyId = validId)
                }
            }

            is DomainAction.SetScenario -> {
                if (activeMission(s) == null && s.orders.none { it.status == OrderStatus.Pending }) {
                    s = s.copy(scenario = action.value)
                }
            }

            is DomainAction.SaveProperty -> {
                if (
                    activeMission(s) == null &&
                    s.orders.none { it.status == OrderStatus.Pending } &&
                    propertySaveReason(s, action.property).isBlank()
                ) {
                    val clean = action.property.copy(
                        name = action.property.name.trim(),
                        address = action.property.address.trim(),
                    )
                    val exists = s.properties.any { it.id == clean.id }
                    val updatedList = if (exists) {
                        s.properties.map { if (it.id == clean.id) clean else it }
                    } else {
                        s.properties + clean
                    }
                    s = s.copy(properties = updatedList, checks = false, checksPropertyId = null)
                    addEvent("Vivienda y recorrido guardados")
                }
            }

            DomainAction.RejectNext -> s = s.copy(rejectNext = true)

            is DomainAction.SetNetwork -> {
                val wasOnline = s.link
                s = s.copy(link = action.online)
                if (!action.online && wasOnline) {
                    s = s.copy(
                        reconciled = false,
                        orders = s.orders.map { if (it.status == OrderStatus.Pending) it.copy(interrupted = true) else it },
                    )
                    addAlert("Enlace interrumpido: movimiento físico no verificable", AlertSeverity.Warning, AlertKind.LINK_LOST)
                } else if (action.online && !wasOnline) {
                    s = s.copy(
                        orders = s.orders.map { order ->
                            when {
                                order.status == OrderStatus.Pending -> order.copy(interrupted = true)
                                order.effect == "aceptada; esperando telemetría" ->
                                    order.copy(effect = "no verificado por corte; no se reenvía")
                                else -> order
                            }
                        },
                        movement = false,
                        lastUpdateMs = nowMs,
                        reconciled = true,
                        alerts = s.alerts.map { if (it.kind == AlertKind.LINK_LOST) it.copy(active = false) else it },
                    )
                    val active = activeMission(s)
                    if (active != null) {
                        if (active.status == MissionStatus.Returning) {
                            s = s.copy(location = "P") // el robot simulado del teléfono vuelve a P al instante
                            finishMission(MissionStatus.Incomplete)
                        } else {
                            updateActiveMission { it.copy(status = MissionStatus.Paused) }
                        }
                    }
                    addEvent("Reconexión: estado reconciliado, sin movimiento ni reenvío. Requiere acción nueva.")
                }
            }

            is DomainAction.SetBattery -> setBatteryLevel(action.value)

            DomainAction.SimulateFall -> {
                addAlert(
                    "Caída del robot: inspección abortada. Requiere comprobación presencial",
                    AlertSeverity.Critical,
                    AlertKind.FALL,
                )
                finishMission(MissionStatus.Aborted)
                s = s.copy(robot = RobotState.Fallen)
            }

            is DomainAction.Recover -> {
                if (action.presence && s.battery > 10 && activeMission(s) == null) {
                    s = s.copy(
                        robot = RobotState.Ready,
                        location = "P", // la persona en el lugar deja el robot en el punto seguro
                        movement = false,
                        checks = false,
                        alerts = s.alerts.map {
                            if (it.kind == AlertKind.FALL || it.kind == AlertKind.RETURN_BLOCKED) it.copy(active = false) else it
                        },
                    )
                    addEvent("Recuperación presencial: solo robot listo; iniciar una inspección nueva.")
                }
            }

            DomainAction.BlockPath -> triggerBlock()

            is DomainAction.SetTimeRatio -> {
                val active = activeMission(s)
                val roomName = active?.property?.route?.getOrNull(active.index)
                val room = if (roomName != null) active.rooms[roomName] else null
                if (active != null && roomName != null && room != null) {
                    val stuck = action.value > 2f
                    updateActiveMission { mission ->
                        mission.copy(
                            status = if (stuck) MissionStatus.Stuck else mission.status,
                            rooms = mission.rooms + (roomName to room.copy(timeRatio = action.value)),
                        )
                    }
                    if (stuck) {
                        s = s.copy(movement = false)
                        addAlert(
                            "El tramo tarda más del doble de lo previsto: el robot quedó trabado",
                            AlertSeverity.Warning,
                            AlertKind.DELAY,
                        )
                    }
                }
            }

            DomainAction.RequestStabilization -> {
                val active = activeMission(s)
                val roomName = active?.property?.route?.getOrNull(active.index)
                val room = if (roomName != null) active.rooms[roomName] else null
                if (active != null && roomName != null && room != null) {
                    val count = room.stabilizationRequests + 1
                    updateActiveMission { mission ->
                        mission.copy(
                            status = if (count >= 2) MissionStatus.Paused else mission.status,
                            rooms = mission.rooms + (roomName to room.copy(stabilizationRequests = count)),
                        )
                    }
                    addEvent("Pedido de estabilización del tramo")
                    if (count >= 2) {
                        s = s.copy(movement = false)
                        addAlert("Segundo pedido de estabilización: pausa obligatoria", AlertSeverity.Warning, AlertKind.STABILIZATION)
                    }
                }
            }

            DomainAction.ResolveCause -> {
                val active = activeMission(s)
                if (active != null) {
                    updateActiveMission { mission ->
                        mission.copy(
                            rooms = mission.rooms.mapValues { (_, r) ->
                                r.copy(blocked = false, timeRatio = 1f)
                            },
                        )
                    }
                    s = s.copy(
                        alerts = s.alerts.map { al ->
                            if (
                                al.missionId == active.id &&
                                al.kind !in CAUSE_OUTSIDE_SITE &&
                                al.severity != AlertSeverity.Critical
                            ) {
                                al.copy(active = false)
                            } else {
                                al
                            }
                        },
                    )
                    addEvent("Causa de paso/demora/estabilización resuelta; no reanuda.")
                }
            }

            is DomainAction.ClearPath -> {
                // Solo despeja el tramo y apaga sus alertas; reanudar sigue siendo una orden nueva (C03).
                val active = activeMission(s)
                if (active != null && clearPathReason(s, action.presence).isEmpty()) {
                    updateActiveMission { mission ->
                        mission.copy(rooms = mission.rooms.mapValues { (_, r) -> r.copy(blocked = false, timeRatio = 1f) })
                    }
                    s = s.copy(
                        alerts = s.alerts.map { al ->
                            if (al.missionId == active.id && (al.kind == AlertKind.BLOCKED_PATH || al.kind == AlertKind.DELAY)) {
                                al.copy(active = false)
                            } else {
                                al
                            }
                        },
                    )
                    addEvent("El operador confirmó en el lugar que despejó el paso; no reanuda.")
                }
            }

            DomainAction.Tick -> {
                // Expire pending orders after 5 seconds
                s.orders.filter { it.status == OrderStatus.Pending && nowMs - it.createdAtMs >= 5000L }
                    .forEach { pending ->
                        s = s.copy(
                            orders = s.orders.map {
                                if (it.id == pending.id) {
                                    it.copy(
                                        status = OrderStatus.NoResponse,
                                        reason = "5 s sin respuesta; no se reenvía",
                                        updatedAtMs = nowMs,
                                    )
                                } else {
                                    it
                                }
                            },
                        )
                        addEvent("${pending.id}: sin respuesta")
                    }

                if (!s.link) return s
                s = s.copy(lastUpdateMs = nowMs)

                // Phase 2: Verify confirmed orders waiting for telemetry
                s.orders.filter {
                    it.status == OrderStatus.Confirmed &&
                        it.effect == "aceptada; esperando telemetría" &&
                        nowMs - it.updatedAtMs >= 1000L
                }.forEach { order ->
                    val target = s.missions.find { it.id == order.missionId }
                    val live = activeMission(s)
                    val moving = order.command in setOf(Command.C01, Command.C03, Command.C05)
                    val valid = when {
                        moving -> live != null &&
                            live.id == order.missionId &&
                            live.status == (if (order.command == Command.C05) MissionStatus.Returning else MissionStatus.Running) &&
                            s.robot == RobotState.Busy
                        order.command == Command.C02 -> target?.status == MissionStatus.Paused
                        order.command == Command.C04 -> target?.status == MissionStatus.Cancelled
                        order.command == Command.C06 -> s.robot == RobotState.Stopped
                        else -> true
                    }
                    val effect = if (valid) {
                        "efecto verificado en la telemetría"
                    } else {
                        "efecto no verificado: estado cambió; no se ejecuta ni reenvía"
                    }
                    s = s.copy(
                        orders = s.orders.map {
                            if (it.id == order.id) it.copy(effect = effect, updatedAtMs = nowMs) else it
                        },
                        movement = if (moving && valid) true else s.movement,
                    )
                    addEvent("${order.id}: $effect", order.missionId)
                }

                // Phase 1: Accept or reject pending orders after 1 second
                s.orders.filter {
                    it.status == OrderStatus.Pending && !it.interrupted && nowMs - it.createdAtMs >= 1000L
                }.forEach { order ->
                    if (s.rejectNext) {
                        val reason = "El robot rechazó la orden. Revisá el estado antes de volver a intentar."
                        s = s.copy(
                            rejectNext = false,
                            orders = s.orders.map {
                                if (it.id == order.id) {
                                    it.copy(
                                        status = OrderStatus.Rejected,
                                        reason = reason,
                                        effect = "sin ejecución",
                                        updatedAtMs = nowMs,
                                    )
                                } else {
                                    it
                                }
                            },
                        )
                        addEvent("${order.id}: rechazada — $reason", order.missionId)
                    } else {
                        val checkState = s.copy(orders = s.orders.filterNot { it.id == order.id })
                        val reason = disabledReason(checkState, order.command, nowMs, order.args)
                        if (reason.isNotBlank()) {
                            s = s.copy(
                                orders = s.orders.map {
                                    if (it.id == order.id) {
                                        it.copy(
                                            status = OrderStatus.Rejected,
                                            reason = reason,
                                            effect = "sin ejecución",
                                            updatedAtMs = nowMs,
                                        )
                                    } else {
                                        it
                                    }
                                },
                            )
                            addEvent("${order.id}: rechazada — $reason", order.missionId)
                        } else {
                            s = s.copy(
                                orders = s.orders.map {
                                    if (it.id == order.id) {
                                        it.copy(
                                            status = OrderStatus.Confirmed,
                                            effect = "aceptada; esperando telemetría",
                                            updatedAtMs = nowMs,
                                        )
                                    } else {
                                        it
                                    }
                                },
                            )
                            val accepted = acceptOrder(order.id)
                            addEvent("${order.id}: confirmada", accepted?.missionId ?: order.missionId)
                        }
                    }
                }

                // Step live mission movement
                val live = activeMission(s) ?: return s
                if (!s.movement || nowMs < s.nextStepMs) return s
                s = s.copy(nextStepMs = nowMs + 1000L)
                if (s.battery > 21) s = s.copy(battery = s.battery - 1)

                if (live.status == MissionStatus.Returning) {
                    s = s.copy(location = "P")
                    val finalStatus = if (computeReport(live).progress == 100) {
                        MissionStatus.Completed
                    } else {
                        MissionStatus.Incomplete
                    }
                    finishMission(finalStatus)
                    return s
                }
                if (live.status != MissionStatus.Running) return s

                val roomName = live.property.route.getOrNull(live.index) ?: return s
                val currentRoom = live.rooms[roomName] ?: return s
                val nextCoverage = (currentRoom.coverage + 0.25f).coerceAtMost(1f)
                val nominalCounts = intArrayOf(1, 2, 0, 1)
                val count = if (live.scenario == Scenario.ExcessObstacles && live.index == 0) {
                    6
                } else {
                    nominalCounts[live.index % nominalCounts.size]
                }
                val nextIds = currentRoom.ids.toMutableList()
                val targetCount = ceil(count * nextCoverage).toInt()
                for (i in 0 until targetCount) {
                    val objId = "$roomName:objeto-${i + 1}"
                    if (objId !in nextIds) nextIds.add(objId)
                }
                val updatedRoom = currentRoom.copy(coverage = nextCoverage, ids = nextIds)
                s = s.copy(location = roomName)
                updateActiveMission { it.copy(rooms = it.rooms + (roomName to updatedRoom)) }

                if (!s.scenarioFired) {
                    s = s.copy(scenarioFired = true)
                    when (live.scenario) {
                        Scenario.LowBattery -> setBatteryLevel(20)
                        Scenario.Blocked -> triggerBlock()
                        Scenario.Disconnect -> {
                            s = s.copy(link = false, reconciled = false)
                            addAlert(
                                "Enlace interrumpido: movimiento físico no verificable",
                                AlertSeverity.Warning,
                                AlertKind.LINK_LOST,
                            )
                        }
                        else -> Unit
                    }
                }

                if (nextCoverage >= 1f) {
                    addEvent("Ambiente $roomName: ${updatedRoom.ids.size} obstáculos únicos; cobertura completa.")
                    val nextIndex = live.index + 1
                    if (nextIndex >= live.property.route.size) {
                        updateActiveMission { it.copy(index = nextIndex, status = MissionStatus.Returning) }
                        s = s.copy(location = "Regresando a P")
                    } else {
                        updateActiveMission { it.copy(index = nextIndex) }
                    }
                }
            }
        }
        return s
    }
}
