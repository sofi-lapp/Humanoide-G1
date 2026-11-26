package ar.habitat.di

import android.content.Context
import ar.habitat.data.local.DataStoreSettings
import ar.habitat.data.local.HabitatDatabase
import ar.habitat.data.local.RoomHabitatCache
import ar.habitat.data.remote.HabitatNetwork
import ar.habitat.data.remote.CombinedRobotDiscovery
import ar.habitat.data.remote.NsdRobotDiscovery
import ar.habitat.data.remote.ProbeRobotDiscovery
import ar.habitat.data.remote.RobotDiscovery
import ar.habitat.data.repository.AlertNotifier
import ar.habitat.data.repository.DemoHabitatRepository
import ar.habitat.data.repository.HabitatRepository
import ar.habitat.data.repository.RemoteHabitatRepository
import ar.habitat.data.repository.RepositoryFactory
import ar.habitat.data.repository.SettingsStore
import ar.habitat.ui.notifications.AndroidAlertNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.map

/**
 * Inyección de dependencias manual: un único lugar crea las piezas con estado (red, bases, preferencias) y las
 * reparte. Cada repositorio recibe su propio scope y lo cancela en `close()`.
 */
class AppContainer(context: Context) : RepositoryFactory {
    private val network = HabitatNetwork()
    private val demoDb by lazy { HabitatDatabase.open(context, "habitat-demo.db") }
    private val remoteDb by lazy { HabitatDatabase.open(context, "habitat-remote-cache.db") }

    val settings: SettingsStore = DataStoreSettings(context.applicationContext)
    val discovery: RobotDiscovery = CombinedRobotDiscovery(
        NsdRobotDiscovery(context),
        ProbeRobotDiscovery(network, settings.serverUrl.map { saved -> listOf(saved, ProbeRobotDiscovery.EMULATOR_URL) }),
    )

    /** Notificaciones del sistema para alertas críticas con la app en segundo plano. */
    val alertNotifier: AlertNotifier by lazy { AndroidAlertNotifier(context) }

    override fun demo(operator: String): HabitatRepository =
        DemoHabitatRepository(RoomHabitatCache(demoDb.dao(), "demo"), newScope(), operator = operator)

    override fun remote(baseUrl: String, operator: String, pairingCode: String?): HabitatRepository = RemoteHabitatRepository(
        baseUrl = baseUrl,
        operator = operator,
        pairingCode = pairingCode,
        service = network.service(baseUrl),
        telemetry = network,
        cache = RoomHabitatCache(remoteDb.dao(), baseUrl),
        scope = newScope(),
    )

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
}
