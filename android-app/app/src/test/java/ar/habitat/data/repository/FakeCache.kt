package ar.habitat.data.repository

class FakeCache(var stored: CachedHistory? = null) : HabitatCache {
    var saves = 0
    override suspend fun load(): CachedHistory? = stored
    override suspend fun save(history: CachedHistory) {
        saves++
        stored = history
    }
}
