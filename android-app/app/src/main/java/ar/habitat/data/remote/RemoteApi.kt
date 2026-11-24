package ar.habitat.data.remote

import ar.habitat.domain.DomainAction
import ar.habitat.model.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Instantánea que publica el backend: el estado completo y su reloj. */
data class Snapshot(val serverNowMs: Long, val robotAdapter: String, val state: DomainState)

/**
 * Cliente del backend de Habitat Inspection (REST + WebSocket de telemetría).
 * Las llamadas bloqueantes deben hacerse fuera del hilo principal.
 */
class RemoteApi(rawUrl: String) {
    val baseUrl: String = normalize(rawUrl)

    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .build()

    private val wsClient = http.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(5, TimeUnit.SECONDS)
        .build()

    @Throws(IOException::class)
    fun fetchState(): Snapshot {
        val request = Request.Builder().url("$baseUrl/api/state").get().build()
        return parseSnapshot(JSONObject(execute(request)))
    }

    /** Envía una intención al backend, que decide y devuelve el estado resultante. */
    @Throws(IOException::class)
    fun send(action: DomainAction): Snapshot? {
        val body = actionToJson(action) ?: return null
        val request = Request.Builder()
            .url("$baseUrl/api/actions")
            .post(body.toString().toRequestBody(JSON))
            .build()
        return parseSnapshot(JSONObject(execute(request)))
    }

    fun openTelemetry(
        onSnapshot: (Snapshot) -> Unit,
        onClosed: (Throwable?) -> Unit,
    ): WebSocket {
        val wsUrl = baseUrl.replaceFirst("http", "ws") + "/ws/telemetry"
        return wsClient.newWebSocket(
            Request.Builder().url(wsUrl).build(),
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching { parseSnapshot(JSONObject(text)) }.onSuccess(onSnapshot)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = onClosed(null)
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = onClosed(t)
            },
        )
    }

    private fun execute(request: Request): String =
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching { JSONObject(text).optString("detail") }.getOrDefault("")
                throw IOException("HTTP ${response.code}${if (detail.isNotBlank()) ": $detail" else ""}")
            }
            text
        }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun normalize(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "http://$trimmed"
        }
    }
}

// ---------- acciones → JSON ----------

internal fun propertyToJson(p: Property) = JSONObject()
    .put("id", p.id)
    .put("name", p.name)
    .put("address", p.address)
    .put("rooms", JSONArray(p.rooms))
    .put("route", JSONArray(p.route))

private fun argsToJson(a: CommandArgs) = JSONObject().apply {
    a.property?.let { put("property", propertyToJson(it)) }
    put("confirmed", a.confirmed)
    put("presence", a.presence)
    a.alertId?.let { put("alertId", it) }
}

/** `null` para acciones que son solo locales (el Tick lo produce el backend). */
internal fun actionToJson(action: DomainAction): JSONObject? = when (action) {
    DomainAction.Tick -> null
    is DomainAction.SendCommand -> JSONObject().put("type", "SendCommand")
        .put("command", action.command.name).put("args", argsToJson(action.args))
    is DomainAction.SetChecks -> JSONObject().put("type", "SetChecks").put("value", action.value)
    is DomainAction.SetScenario -> JSONObject().put("type", "SetScenario").put("value", action.value.name)
    is DomainAction.SaveProperty -> JSONObject().put("type", "SaveProperty").put("property", propertyToJson(action.property))
    is DomainAction.SetNetwork -> JSONObject().put("type", "SetNetwork").put("online", action.online)
    is DomainAction.SetBattery -> JSONObject().put("type", "SetBattery").put("value", action.value)
    DomainAction.SimulateFall -> JSONObject().put("type", "SimulateFall")
    is DomainAction.Recover -> JSONObject().put("type", "Recover").put("presence", action.presence)
    DomainAction.BlockPath -> JSONObject().put("type", "BlockPath")
    DomainAction.ResolveCause -> JSONObject().put("type", "ResolveCause")
    is DomainAction.SetTimeRatio -> JSONObject().put("type", "SetTimeRatio").put("value", action.value.toDouble())
    DomainAction.RequestStabilization -> JSONObject().put("type", "RequestStabilization")
    DomainAction.RejectNext -> JSONObject().put("type", "RejectNext")
}

// ---------- JSON → modelos ----------

private fun JSONObject.strOrNull(key: String): String? = if (isNull(key)) null else getString(key)
private fun JSONObject.longOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)
private fun JSONArray.strings(): List<String> = List(length()) { getString(it) }
private inline fun <T> JSONArray.mapObjects(f: (JSONObject) -> T): List<T> = List(length()) { f(getJSONObject(it)) }

internal fun parseProperty(o: JSONObject) = Property(
    id = o.getString("id"),
    name = o.getString("name"),
    address = o.getString("address"),
    rooms = o.getJSONArray("rooms").strings(),
    route = o.getJSONArray("route").strings(),
)

private fun parseRoom(o: JSONObject) = RoomResult(
    ids = o.getJSONArray("ids").strings(),
    coverage = o.getDouble("coverage").toFloat(),
    blocked = o.getBoolean("blocked"),
    timeRatio = o.getDouble("timeRatio").toFloat(),
    stabilizationRequests = o.getInt("stabilizationRequests"),
)

private fun parseMission(o: JSONObject): Mission {
    val rooms = o.getJSONObject("rooms")
    val ordered = LinkedHashMap<String, RoomResult>()
    rooms.keys().forEach { ordered[it] = parseRoom(rooms.getJSONObject(it)) }
    return Mission(
        id = o.getString("id"),
        property = parseProperty(o.getJSONObject("property")),
        scenario = Scenario.valueOf(o.getString("scenario")),
        status = MissionStatus.valueOf(o.getString("status")),
        rooms = ordered,
        index = o.getInt("index"),
        startedAtMs = o.getLong("startedAtMs"),
        endedAtMs = o.longOrNull("endedAtMs"),
    )
}

private fun parseArgs(o: JSONObject?): CommandArgs =
    if (o == null) CommandArgs() else CommandArgs(
        property = o.optJSONObject("property")?.let(::parseProperty),
        confirmed = o.optBoolean("confirmed"),
        presence = o.optBoolean("presence"),
        alertId = o.strOrNull("alertId"),
    )

private fun parseOrder(o: JSONObject) = DomainOrder(
    id = o.getString("id"),
    command = Command.valueOf(o.getString("command")),
    status = OrderStatus.valueOf(o.getString("status")),
    createdAtMs = o.getLong("createdAtMs"),
    updatedAtMs = o.getLong("updatedAtMs"),
    reason = o.optString("reason"),
    effect = o.optString("effect"),
    args = parseArgs(o.optJSONObject("args")),
    interrupted = o.optBoolean("interrupted"),
    missionId = o.strOrNull("missionId"),
)

private fun parseAlert(o: JSONObject) = AlertItem(
    id = o.getString("id"),
    text = o.getString("text"),
    severity = AlertSeverity.valueOf(o.getString("severity")),
    acknowledged = o.getBoolean("acknowledged"),
    active = o.getBoolean("active"),
    occurredAtMs = o.getLong("occurredAtMs"),
    acknowledgedAtMs = o.longOrNull("acknowledgedAtMs"),
    missionId = o.strOrNull("missionId"),
)

internal fun parseState(o: JSONObject) = DomainState(
    properties = o.getJSONArray("properties").mapObjects(::parseProperty),
    missions = o.getJSONArray("missions").mapObjects(::parseMission),
    orders = o.getJSONArray("orders").mapObjects(::parseOrder),
    alerts = o.getJSONArray("alerts").mapObjects(::parseAlert),
    events = o.getJSONArray("events").mapObjects {
        InspectionEvent(it.getString("id"), it.getLong("atMs"), it.getString("text"), it.strOrNull("missionId"))
    },
    robot = RobotState.valueOf(o.getString("robot")),
    battery = o.getInt("battery"),
    link = o.getBoolean("link"),
    lastUpdateMs = o.getLong("lastUpdateMs"),
    movement = o.getBoolean("movement"),
    location = o.getString("location"),
    checks = o.getBoolean("checks"),
    reconciled = o.getBoolean("reconciled"),
    returnPossible = o.getBoolean("returnPossible"),
    scenario = Scenario.valueOf(o.getString("scenario")),
    scenarioFired = o.getBoolean("scenarioFired"),
    rejectNext = o.getBoolean("rejectNext"),
    warning = o.optString("warning"),
    sequence = o.getInt("sequence"),
    nextStepMs = o.getLong("nextStepMs"),
)

internal fun parseSnapshot(o: JSONObject) = Snapshot(
    serverNowMs = o.getLong("serverNowMs"),
    robotAdapter = o.optString("robotAdapter"),
    state = parseState(o.getJSONObject("state")),
)
