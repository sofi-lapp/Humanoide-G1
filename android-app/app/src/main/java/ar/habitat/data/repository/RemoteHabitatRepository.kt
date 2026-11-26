package ar.habitat.data.repository

import ar.habitat.data.remote.HabitatService
import ar.habitat.data.remote.Session
import ar.habitat.data.remote.SessionRequest
import ar.habitat.data.remote.Snapshot
import ar.habitat.data.remote.TelemetrySource
import ar.habitat.data.remote.actionBody
import ar.habitat.domain.DomainAction
import ar.habitat.model.DomainState
import com.squareup.moshi.JsonDataException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.squareup.moshi.Moshi
import retrofit2.HttpException
import java.io.IOException

/**
 * El backend decide; este repositorio solo trae su estado (REST + WebSocket) y le envía intenciones.
 * Guarda propiedades e historial en [cache] para poder mostrarlos sin conexión. Es dueño de [scope].
 * Antes de nada abre la sesión de [operator]: el backend acepta órdenes de un solo operador a la vez.
 */
class RemoteHabitatRepository(
    private val baseUrl: String,
    private val operator: String,
    /** Identifica a este teléfono ante el backend: la sesión viva solo la reabre el mismo dispositivo. */
    private val deviceId: String,
    private val service: HabitatService,
    private val telemetry: TelemetrySource,
    private val cache: HabitatCache,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val pairingCode: String? = null,
    /** Donde corre el cierre de sesión al salir: [scope] ya está cancelado para entonces. */
    private val releaseScope: CoroutineScope = CoroutineScope(Dispatchers.IO),
) : HabitatRepository {
    private val _snapshots = MutableStateFlow<RepoSnapshot?>(null)
    override val snapshots: StateFlow<RepoSnapshot?> = _snapshots.asStateFlow()
    private val history = HistoryWriter(cache, clock)
    private var telemetryJob: Job? = null
    @Volatile private var token: String? = null

    override suspend fun start(): Result<DataSource> {
        val session = openSession()
        // El servidor respondió y dijo que no (otro operador, código incorrecto): no se opera ni se muestra lo guardado.
        session.exceptionOrNull()?.takeIf { it.cause is HttpException }?.let { return Result.failure(it) }
        val first = if (session.isSuccess) call { service.state() } else Result.failure(session.exceptionOrNull()!!)
        first.getOrNull()?.let {
            publish(it)
            listen()
            return Result.success(DataSource.Live)
        }
        val cached = cache.load() ?: return Result.failure(first.exceptionOrNull()!!)
        // Sin enlace la interfaz deshabilita todos los comandos: lo guardado se puede mirar, no operar.
        val offline = DomainState(
            properties = cached.properties, missions = cached.missions, link = false, lastUpdateMs = cached.savedAtMs,
            battery = cached.battery, robot = cached.robot, // último dato conocido; la interfaz lo marca «Sin enlace»
        )
        _snapshots.value = RepoSnapshot(offline, cached.savedAtMs, DataSource.Cache)
        listen() // si el servidor vuelve, la telemetría reemplaza lo guardado por el estado en vivo
        return Result.success(DataSource.Cache)
    }

    override suspend fun dispatch(action: DomainAction): Result<Unit> {
        val body = actionBody(action) ?: return Result.success(Unit)
        return call { service.send(token, body) }.map { publish(it) }
    }

    override fun close() {
        scope.cancel()
        // Libera el robot para otro operador; si no llega, la sesión vence sola (SESSION_TTL_MS del backend).
        token?.let { t -> releaseScope.launch { runCatching { service.closeSession(t) } } }
        token = null
    }

    private suspend fun openSession(): Result<Session> =
        call { service.openSession(SessionRequest(operator, deviceId, pairingCode?.ifBlank { null })) }.onSuccess { token = it.token }

    private suspend fun publish(snapshot: Snapshot) {
        val previous = _snapshots.value
        // REST y WebSocket pueden llegar desordenados: nunca se pisa un estado más nuevo con uno viejo.
        if (previous?.source == DataSource.Live && snapshot.serverNowMs < previous.serverNowMs) return
        _snapshots.value = RepoSnapshot(
            snapshot.state, snapshot.serverNowMs, DataSource.Live, snapshot.testActions, snapshot.operator,
        )
        history.save(snapshot.state)
    }

    private fun listen() {
        telemetryJob?.cancel()
        telemetryJob = scope.launch {
            var backoffMs = 1_000L
            var reconnecting = false
            while (isActive) {
                // Sin sesión (arrancó desde lo guardado) o al reconectar (el servidor pudo reiniciarse y olvidarla), se
                // reabre: el mismo dispositivo reemplaza su token. Si la tomó otro, se sigue mirando sin poder operar.
                if (reconnecting || token == null) openSession()
                reconnecting = true
                try {
                    telemetry.open(baseUrl, token).collect {
                        backoffMs = 1_000L
                        publish(it)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Socket caído: sin datos nuevos la interfaz ya muestra «datos antiguos» y «desconectado».
                }
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(10_000L)
            }
        }
    }
}

private val errorAdapter = Moshi.Builder().build().adapter(Map::class.java)

/** Ejecuta una llamada de red y convierte sus fallas en un mensaje que se le puede mostrar al operador. */
internal suspend fun <T> call(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: HttpException) {
    val detail = runCatching { errorAdapter.fromJson(e.response()?.errorBody()?.string().orEmpty())?.get("detail") as? String }
        .getOrNull().orEmpty()
    Result.failure(IOException("HTTP ${e.code()}${if (detail.isNotBlank()) ": $detail" else ""}", e))
} catch (e: JsonDataException) {
    Result.failure(IOException("Respuesta inválida del servidor: ${e.message}", e))
} catch (e: IOException) {
    Result.failure(e)
}
