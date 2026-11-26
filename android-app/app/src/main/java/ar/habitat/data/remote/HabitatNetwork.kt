package ar.habitat.data.remote

import ar.habitat.domain.DomainAction
import ar.habitat.model.CommandArgs
import ar.habitat.model.DomainState
import ar.habitat.model.Property
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

/** Instantánea que publica el backend: el estado completo y su reloj. El JSON espeja los modelos del dominio. */
data class Snapshot(
    val serverNowMs: Long,
    /** El backend publica si acepta las acciones del «Simulador de pruebas»; los anteriores a esto siempre las aceptaban. */
    val testActions: Boolean = true,
    /** Quién tiene la sesión de operador en el backend (null: nadie, o un backend anterior a las sesiones). */
    val operator: String? = null,
    val state: DomainState,
)

/**
 * Pedido y respuesta de `POST /api/session`: un solo operador manda órdenes; el token va en cada una. La sesión es
 * del dispositivo ([deviceId], aleatorio y guardado en DataStore): solo este teléfono la reabre mientras esté viva.
 */
data class SessionRequest(val operator: String, val deviceId: String, val code: String? = null)
data class Session(val token: String, val operator: String)

const val SESSION_HEADER = "X-Habitat-Session"

/** Respuesta de `/api/health`: alcanza para saber que del otro lado hay un backend de Habitat. */
data class Health(val ok: Boolean, val robotAdapter: String = "", val testActions: Boolean = false)

/** API REST del backend. Las funciones `suspend` de Retrofit no bloquean el hilo principal. */
interface HabitatService {
    @GET("api/health")
    suspend fun health(): Health

    @GET("api/state")
    suspend fun state(): Snapshot

    @POST("api/session")
    suspend fun openSession(@Body body: SessionRequest): Session

    @DELETE("api/session")
    suspend fun closeSession(@Header(SESSION_HEADER) token: String): retrofit2.Response<Unit>

    /** Sin el token de la sesión vigente el backend responde 401 (o 409 si el robot lo opera otro). */
    @POST("api/actions")
    suspend fun send(@Header(SESSION_HEADER) token: String?, @Body action: Map<String, @JvmSuppressWildcards Any?>): Snapshot
}

/** Telemetría en vivo. Separada de Retrofit porque es un WebSocket, no REST. */
interface TelemetrySource {
    /** Con [token], el socket cuenta como presencia del operador (watchdog); sin él, solo mira. */
    fun open(baseUrl: String, token: String?): Flow<Snapshot>
}

/**
 * Piezas de red compartidas por toda la app: un solo [OkHttpClient] (pool de conexiones y timeouts) y un solo
 * [Moshi]. Antes se creaba un cliente por cada conexión, desperdiciando hilos y conexiones.
 */
class HabitatNetwork : TelemetrySource {
    val moshi: Moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    val snapshotAdapter: JsonAdapter<Snapshot> = moshi.adapter(Snapshot::class.java)

    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .build()

    private val wsClient = http.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(5, TimeUnit.SECONDS)
        .build()

    fun service(baseUrl: String): HabitatService = Retrofit.Builder()
        .baseUrl(normalize(baseUrl) + "/")
        .client(http)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(HabitatService::class.java)

    /** El flujo termina (con error o sin él) cuando se cierra el socket; quien lo colecta decide si reintenta. */
    override fun open(baseUrl: String, token: String?): Flow<Snapshot> = callbackFlow {
        val query = token?.let { "?session=" + java.net.URLEncoder.encode(it, "UTF-8") }.orEmpty()
        val url = normalize(baseUrl).replaceFirst("http", "ws") + "/ws/telemetry" + query
        val socket = wsClient.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { snapshotAdapter.fromJson(text) }.getOrNull()?.let { trySend(it) }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                close(t)
            }
        })
        awaitClose { socket.cancel() }
    }

    companion object {
        fun normalize(raw: String): String {
            // Primero el esquema y después las barras finales: al revés, "http://" quedaba "http:" y se volvía "http://http:".
            val trimmed = raw.trim()
            val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "http://$trimmed"
            return withScheme.trimEnd('/')
        }

        /**
         * La dirección normalizada si Retrofit la puede usar; null si no. Hay que validar ANTES de crear el cliente:
         * `Retrofit.Builder().baseUrl()` lanza una excepción con una URL inválida y tiraba la app.
         */
        fun validUrl(raw: String): String? {
            if (raw.isBlank()) return null
            val trimmed = raw.trim()
            // Otro esquema (ftp://, ws://…) no se completa con http://: quedaría un host absurdo como "ftp".
            if ("://" in trimmed && !trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return null
            val url = normalize(trimmed)
            val parsed = url.toHttpUrlOrNull() ?: return null
            return url.takeIf { parsed.host.isNotBlank() && parsed.host.none(Char::isWhitespace) }
        }
    }
}

// ---------- acciones → cuerpo JSON de POST /api/actions ----------

private fun propertyBody(p: Property) = mapOf(
    "id" to p.id, "name" to p.name, "address" to p.address, "rooms" to p.rooms, "route" to p.route,
)

private fun argsBody(a: CommandArgs) = buildMap {
    a.property?.let { put("property", propertyBody(it)) }
    put("confirmed", a.confirmed)
    put("presence", a.presence)
    a.alertId?.let { put("alertId", it) }
}

/** `null` para acciones que son solo locales (el Tick lo produce el backend). */
internal fun actionBody(action: DomainAction): Map<String, Any?>? = when (action) {
    DomainAction.Tick -> null
    is DomainAction.SendCommand -> mapOf("type" to "SendCommand", "command" to action.command.name, "args" to argsBody(action.args))
    is DomainAction.SetChecks -> mapOf("type" to "SetChecks", "value" to action.value, "propertyId" to action.propertyId)
    is DomainAction.SetScenario -> mapOf("type" to "SetScenario", "value" to action.value.name)
    is DomainAction.SaveProperty -> mapOf("type" to "SaveProperty", "property" to propertyBody(action.property))
    is DomainAction.SetNetwork -> mapOf("type" to "SetNetwork", "online" to action.online)
    is DomainAction.SetBattery -> mapOf("type" to "SetBattery", "value" to action.value)
    DomainAction.SimulateFall -> mapOf("type" to "SimulateFall")
    is DomainAction.Recover -> mapOf("type" to "Recover", "presence" to action.presence)
    is DomainAction.ClearPath -> mapOf("type" to "ClearPath", "presence" to action.presence)
    DomainAction.BlockPath -> mapOf("type" to "BlockPath")
    DomainAction.ResolveCause -> mapOf("type" to "ResolveCause")
    is DomainAction.SetTimeRatio -> mapOf("type" to "SetTimeRatio", "value" to action.value.toDouble())
    DomainAction.RequestStabilization -> mapOf("type" to "RequestStabilization")
    DomainAction.RejectNext -> mapOf("type" to "RejectNext")
}
