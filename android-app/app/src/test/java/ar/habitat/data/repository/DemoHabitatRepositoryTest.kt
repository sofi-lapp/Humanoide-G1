package ar.habitat.data.repository

import ar.habitat.data.MockData
import ar.habitat.domain.DomainAction
import ar.habitat.model.Command
import ar.habitat.model.CommandArgs
import ar.habitat.model.MissionStatus
import ar.habitat.model.Property
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DemoHabitatRepositoryTest {
    private val seed = MockData.createDemoState(1_000L)

    @Test fun `sin datos guardados arranca con la demo`() = runTest(UnconfinedTestDispatcher()) {
        val repo = DemoHabitatRepository(FakeCache(), backgroundScope, clock = { 1_000L }, seed = { seed })
        assertEquals(DataSource.Live, repo.start().getOrThrow())
        assertEquals(seed.properties, repo.snapshots.value!!.state.properties)
    }

    @Test fun `en demo no hay sesion pero se ve quien opera`() = runTest(UnconfinedTestDispatcher()) {
        val repo = DemoHabitatRepository(FakeCache(), backgroundScope, clock = { 1_000L }, seed = { seed }, operator = "Martina")
        repo.start()
        assertEquals("Martina", repo.snapshots.value!!.operator)
    }

    @Test fun `en demo la inspeccion registra al operador local`() = runTest(UnconfinedTestDispatcher()) {
        var now = 1_000L
        val repo = DemoHabitatRepository(FakeCache(), backgroundScope, clock = { now }, seed = { seed }, operator = "Martina")
        repo.start()
        repo.dispatch(DomainAction.SetChecks(true, seed.properties.first().id))
        val prop = seed.properties.first()
        assertTrue(repo.dispatch(DomainAction.SendCommand(Command.C01, CommandArgs(property = prop))).isSuccess)
        now = 2_500L
        repo.dispatch(DomainAction.Tick)
        assertEquals("Martina", repo.snapshots.value!!.state.missions.last().operator)
    }

    @Test fun `una propiedad guardada sobrevive a reiniciar la app`() = runTest(UnconfinedTestDispatcher()) {
        val cache = FakeCache()
        val first = DemoHabitatRepository(cache, backgroundScope, clock = { 1_000L }, seed = { seed })
        first.start()
        val nueva = Property("p-nueva", "Casa Nueva", "Calle Falsa 123", listOf("Living", "Cocina"))
        assertTrue(first.dispatch(DomainAction.SaveProperty(nueva)).isSuccess)

        val reopened = DemoHabitatRepository(cache, backgroundScope, clock = { 2_000L }, seed = { seed })
        reopened.start()
        assertTrue(reopened.snapshots.value!!.state.properties.any { it.id == "p-nueva" })
    }

    @Test fun `en demo una orden no habilitada tambien vuelve como error`() = runTest(UnconfinedTestDispatcher()) {
        val repo = DemoHabitatRepository(FakeCache(), backgroundScope, clock = { 1_000L }, seed = { seed })
        repo.start()
        val result = repo.dispatch(DomainAction.SendCommand(ar.habitat.model.Command.C02))
        assertTrue(result.isFailure)
    }

    @Test fun `una inspeccion viva al cerrar la app vuelve abortada, igual que en el backend`() = runTest(UnconfinedTestDispatcher()) {
        val live = seed.missions.first().copy(id = "m-viva", status = MissionStatus.Running, endedAtMs = null)
        val cache = FakeCache(CachedHistory(seed.properties, seed.missions + live, seed.battery, seed.robot, savedAtMs = 500L))
        val repo = DemoHabitatRepository(cache, backgroundScope, clock = { 1_000L }, seed = { seed })
        repo.start()
        val restored = repo.snapshots.value!!.state.missions.first { it.id == "m-viva" }
        assertEquals(MissionStatus.Aborted, restored.status)
        assertEquals(1_000L, restored.endedAtMs)
    }
}
