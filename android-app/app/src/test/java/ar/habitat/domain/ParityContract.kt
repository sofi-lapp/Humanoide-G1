package ar.habitat.domain

import ar.habitat.model.Command
import ar.habitat.model.CommandArgs
import ar.habitat.model.DomainState
import ar.habitat.model.Property
import ar.habitat.model.Scenario
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File

/**
 * Lectura de `contract/parity` (escenas compartidas con el backend; las genera `backend/tools/parity_fixtures.py`).
 * La vista compacta y el mapeo de acciones espejan los de ese script: si cambian, cambian los dos.
 */
object ParityContract {
    val moshi: Moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val anyAdapter = moshi.adapter(Any::class.java)
    private val PROBED = listOf(Command.C01, Command.C02, Command.C03, Command.C04, Command.C05, Command.C06)

    /** Gradle corre los tests con el directorio del módulo (`android-app/app`): se sube hasta encontrar el contrato. */
    val dir: File = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
        .map { File(it, "contract/parity") }
        .firstOrNull { it.isDirectory }
        ?: error("No se encontró contract/parity desde ${System.getProperty("user.dir")}")

    @Suppress("UNCHECKED_CAST")
    fun read(file: File): Map<String, Any?> = anyAdapter.fromJson(file.readText()) as Map<String, Any?>

    /** Forma comparable: números como Double y sin claves nulas (Moshi omite los null al serializar). */
    fun canon(value: Any?): Any? = when (value) {
        is Map<*, *> -> value.entries.filter { it.value != null }.associate { it.key.toString() to canon(it.value) }
        is List<*> -> value.map(::canon)
        is Number -> value.toDouble()
        else -> value
    }

    fun toJsonValue(state: DomainState): Any? = moshi.adapter(DomainState::class.java).toJsonValue(state)

    // ---------- JSON de POST /api/actions → DomainAction (el inverso de `actionBody` en HabitatNetwork.kt) ----------

    @Suppress("UNCHECKED_CAST")
    private fun property(json: Any?): Property {
        val p = json as Map<String, Any?>
        val rooms = (p["rooms"] as List<String>?).orEmpty()
        return Property(
            id = p["id"] as String? ?: "",
            name = p["name"] as String? ?: "",
            address = p["address"] as String? ?: "",
            rooms = rooms,
            route = p["route"] as List<String>? ?: rooms,
        )
    }

    private fun args(json: Map<String, Any?>?): CommandArgs = CommandArgs(
        property = json?.get("property")?.let(::property),
        confirmed = json?.get("confirmed") as Boolean? ?: false,
        presence = json?.get("presence") as Boolean? ?: false,
        alertId = json?.get("alertId") as String?,
        operator = json?.get("operator") as String?,
    )

    @Suppress("UNCHECKED_CAST")
    fun toAction(body: Map<String, Any?>): DomainAction = when (val type = body["type"]) {
        "Tick" -> DomainAction.Tick
        "SendCommand" -> DomainAction.SendCommand(
            Command.valueOf(body["command"] as String),
            args(body["args"] as Map<String, Any?>?),
        )
        "SetChecks" -> DomainAction.SetChecks(body["value"] as Boolean, body["propertyId"] as String?)
        "SetScenario" -> DomainAction.SetScenario(Scenario.valueOf(body["value"] as String))
        "SaveProperty" -> DomainAction.SaveProperty(property(body["property"]))
        "Recover" -> DomainAction.Recover(body["presence"] as Boolean? ?: false)
        "ClearPath" -> DomainAction.ClearPath(body["presence"] as Boolean? ?: false)
        "SetNetwork" -> DomainAction.SetNetwork(body["online"] as Boolean)
        "SetBattery" -> DomainAction.SetBattery((body["value"] as Number).toInt())
        "SimulateFall" -> DomainAction.SimulateFall
        "BlockPath" -> DomainAction.BlockPath
        "ResolveCause" -> DomainAction.ResolveCause
        "SetTimeRatio" -> DomainAction.SetTimeRatio((body["value"] as Number).toFloat())
        "RequestStabilization" -> DomainAction.RequestStabilization
        "RejectNext" -> DomainAction.RejectNext
        else -> error("Acción desconocida en el contrato: $type")
    }

    // ---------- vista compacta (la misma que `view` del generador) ----------

    private fun probeArgs(state: DomainState, command: Command, probeProperty: String?): CommandArgs =
        if (command == Command.C01) {
            CommandArgs(property = state.properties.firstOrNull { it.id == probeProperty } ?: state.properties.first())
        } else {
            CommandArgs(confirmed = command in setOf(Command.C04, Command.C05, Command.C06))
        }

    fun view(state: DomainState, nowMs: Long, seedMissions: Set<String>, seedOrders: Set<String>, probeProperty: String?) =
        mapOf(
            "sequence" to state.sequence,
            "missions" to state.missions.filter { it.id !in seedMissions }.map { m ->
                mapOf(
                    "id" to m.id,
                    "status" to m.status.name,
                    "index" to m.index,
                    "operator" to m.operator,
                    "progress" to HabitatDomain.computeReport(m).progress,
                    "verdict" to HabitatDomain.computeReport(m).verdict,
                    "rooms" to m.rooms.mapValues { (_, r) ->
                        mapOf("coverage" to r.coverage, "blocked" to r.blocked, "ids" to r.ids.toSet().size)
                    },
                )
            },
            "robot" to state.robot.name,
            "location" to state.location,
            "link" to state.link,
            "movement" to state.movement,
            "battery" to state.battery,
            "checks" to state.checks,
            "checksPropertyId" to state.checksPropertyId,
            "alerts" to state.alerts.filter { it.active }.map { it.kind.name },
            "orders" to state.orders.filter { it.id !in seedOrders }.map { "${it.id} ${it.command.name} ${it.status.name}" },
            "disabled" to PROBED.associate {
                it.name to HabitatDomain.disabledReason(state, it, nowMs, probeArgs(state, it, probeProperty))
            },
            "clearPath" to HabitatDomain.clearPathReason(state, presence = true),
        )
}
