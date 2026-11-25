package ar.habitat.data.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.ArrayDeque

/** Un backend de Habitat que se anunció en la red local. */
data class DiscoveredRobot(val name: String, val url: String, val robot: String)

/** Arma el robot descubierto con lo que publica el anuncio DNS-SD (IPv6 entre corchetes). */
fun discoveredRobot(serviceName: String, host: String, port: Int, attributes: Map<String, String>): DiscoveredRobot {
    val hostPart = if (':' in host) "[$host]" else host
    return DiscoveredRobot(serviceName, "http://$hostPart:$port", attributes["robot"].orEmpty())
}

/** Busca backends en la red. La app no depende de NsdManager: los tests usan una implementación falsa. */
interface RobotDiscovery {
    /** Lista viva de robots encontrados; se actualiza cuando aparecen o desaparecen. */
    fun discover(): Flow<List<DiscoveredRobot>>
}

/**
 * Descubrimiento con NsdManager (mDNS / DNS-SD), el servicio del sistema para encontrar servicios en la red local,
 * como impresoras o Chromecast. El backend publica `_habitat._tcp` (backend/habitat/announce.py).
 * El emulador no recibe multicast (está detrás de una NAT): ahí no encuentra nada y queda la dirección manual.
 */
class NsdRobotDiscovery(context: Context) : RobotDiscovery {
    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager

    override fun discover(): Flow<List<DiscoveredRobot>> = callbackFlow {
        val found = LinkedHashMap<String, DiscoveredRobot>()
        // En las versiones de Android previas a la 14, NsdManager resuelve de a un servicio por vez: se encolan.
        val pending = ArrayDeque<NsdServiceInfo>()
        var resolving = false

        fun resolveNext() {
            val next = pending.pollFirst() ?: run { resolving = false; return }
            resolving = true
            @Suppress("DEPRECATION")
            nsd.resolveService(next, object : NsdManager.ResolveListener {
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val host = info.host?.hostAddress
                    if (host != null) {
                        val attrs = info.attributes.mapValues { (_, v) -> v?.toString(Charsets.UTF_8).orEmpty() }
                        found[info.serviceName] = discoveredRobot(info.serviceName, host, info.port, attrs)
                        trySend(found.values.toList())
                    }
                    resolveNext()
                }

                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = resolveNext()
            })
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                pending.addLast(info)
                if (!resolving) resolveNext()
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                if (found.remove(info.serviceName) != null) trySend(found.values.toList())
            }

            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                close()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }

        trySend(emptyList())
        nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        awaitClose { runCatching { nsd.stopServiceDiscovery(listener) } }
    }

    private companion object {
        const val SERVICE_TYPE = "_habitat._tcp"
    }
}

/**
 * Sondea direcciones conocidas preguntando `/api/health`: la última usada y la PC vista desde el emulador
 * (`10.0.2.2`, una dirección fija que Android reserva para eso). Cubre lo que mDNS no puede: el emulador está detrás
 * de una NAT que no deja pasar multicast. En un teléfono, 10.0.2.2 no existe y el sondeo falla rápido sin molestar.
 */
class ProbeRobotDiscovery(
    private val network: HabitatNetwork,
    private val candidates: Flow<List<String>>,
    private val everyMs: Long = 4_000L,
    private val timeoutMs: Long = 1_500L,
) : RobotDiscovery {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun discover(): Flow<List<DiscoveredRobot>> = candidates.flatMapLatest { raw ->
        val urls = raw.mapNotNull(HabitatNetwork::validUrl).distinct()
        flow {
            while (true) { // se repite: si el backend arranca después que la app, aparece solo
                emit(urls.mapNotNull { url -> probe(url)?.let { toRobot(url, it) } })
                delay(everyMs)
            }
        }
    }

    private suspend fun probe(url: String): Health? = withTimeoutOrNull(timeoutMs) {
        try {
            network.service(url).health().takeIf { it.ok }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // no responde, o responde algo que no es Habitat (un router, otra app)
        }
    }

    private fun toRobot(url: String, health: Health): DiscoveredRobot {
        val host = url.substringAfter("://").substringBefore(':').substringBefore('/')
        val name = if (host == EMULATOR_HOST) "PC del emulador" else "Habitat · $host"
        return DiscoveredRobot(name, url, health.robotAdapter)
    }

    companion object {
        const val EMULATOR_HOST = "10.0.2.2"
        const val EMULATOR_URL = "http://$EMULATOR_HOST:8000"
    }
}

/** Une varias búsquedas (mDNS + sondeo) en una sola lista, sin repetir la misma dirección. */
class CombinedRobotDiscovery(private vararg val sources: RobotDiscovery) : RobotDiscovery {
    override fun discover(): Flow<List<DiscoveredRobot>> =
        combine(sources.map { it.discover() }) { lists -> lists.flatMap { it.toList() }.distinctBy { it.url } }
}
