package ar.habitat.data.repository

import ar.habitat.model.DomainState

/**
 * Escribe en el cache solo cuando cambia algo que vale la pena conservar (propiedades, el estado o el ambiente de
 * alguna inspección, la batería o el estado del robot), no en cada tick de 500 ms.
 */
internal class HistoryWriter(private val cache: HabitatCache, private val clock: () -> Long) {
    private var lastKey: Any? = null

    suspend fun save(state: DomainState) {
        val key = listOf(state.properties, state.missions.map { Triple(it.id, it.status, it.index) }, state.battery, state.robot)
        if (key == lastKey) return
        cache.save(CachedHistory(state.properties, state.missions, state.battery, state.robot, clock()))
        lastKey = key
    }
}
