package eng.zheksendin.aiarena

import eng.zheksendin.aiarena.arena.ArenaConfig
import eng.zheksendin.aiarena.arena.ArenaSim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArenaSimTest {

    private val cfg = ArenaConfig(teamSize = 3, seed = 7L, battleTimeout = 30f)

    private fun runBattle(sim: ArenaSim, dt: Float = 1f / 30f) {
        var steps = 0
        while (!sim.finished && steps < 30 * 35) {
            sim.step(dt)
            steps++
        }
        assertTrue("бой должен закончиться", sim.finished)
    }

    @Test
    fun `battle finishes and score is counted`() {
        val sim = ArenaSim(cfg)
        runBattle(sim)
        assertEquals(1, sim.battles)
        assertTrue(sim.redWins + sim.blueWins + sim.draws == 1)
        assertTrue(sim.lastResult.isNotEmpty())
    }

    @Test
    fun `evolve starts next battle with full teams`() {
        val sim = ArenaSim(cfg)
        runBattle(sim)
        sim.evolve()
        assertTrue(!sim.finished)
        assertEquals(cfg.teamSize * 2, sim.fighters.size)
        assertTrue(sim.fighters.all { it.hp == 100f })
    }

    @Test
    fun `fighters take damage during battle`() {
        val sim = ArenaSim(cfg)
        var steps = 0
        while (steps < 30 * 12 && sim.fighters.all { it.hp == 100f }) {
            sim.step(1f / 30f)
            steps++
        }
        assertTrue("за 12 секунд должен быть хоть один удар", steps < 30 * 12)
    }
}
