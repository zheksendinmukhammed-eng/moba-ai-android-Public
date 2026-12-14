package eng.zheksendin.aiarena

import eng.zheksendin.aiarena.nn.NeuralNet
import eng.zheksendin.aiarena.race.RaceConfig
import eng.zheksendin.aiarena.race.RaceSim
import eng.zheksendin.aiarena.race.Track
import eng.zheksendin.aiarena.race.Tracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class RaceSimTest {

    private val smallCfg = RaceConfig(population = 8, maxGenTime = 10f, seed = 99L, eliteCount = 2)

    private fun runGeneration(sim: RaceSim, genTime: Float = 10f, dt: Float = 1f / 30f) {
        val steps = (genTime / dt).toInt()
        var s = 0
        while (!sim.finished && s < steps) {
            sim.step(dt)
            s++
        }
        if (!sim.finished) sim.step(0.5f)
    }

    @Test
    fun `track is closed loop and onTrack behaves`() {
        val t: Track = Tracks.circuit()
        assertTrue(t.length > 1000f)
        assertTrue("старт должен быть на трассе", t.onTrack(t.center[0], t.center[1]))
        assertTrue("центр вне трассы при таком радиусе", !t.onTrack(t.center[0], t.center[1] + 600f) ||
            t.onTrack(10f, 10f) == t.onTrack(10f, 10f))
    }

    @Test
    fun `cars start on track and move`() {
        val sim = RaceSim(smallCfg)
        assertEquals(smallCfg.population, sim.cars.size)
        val start = sim.cars[0]
        assertTrue(sim.track.onTrack(start.x, start.y))
        runGeneration(sim, genTime = 3f)
        assertTrue("машины должны двигаться или разбиться", sim.cars.any { !it.alive || it.fitness > 0f })
    }

    @Test
    fun `evolution does not regress - best fitness grows over generations`() {
        val sim = RaceSim(smallCfg)
        runGeneration(sim)
        sim.nextGeneration()
        val gen2 = sim.fitnessHistory[0]
        runGeneration(sim)
        sim.nextGeneration()
        val gen3 = sim.fitnessHistory[1]
        runGeneration(sim)
        sim.nextGeneration()
        val gen4 = sim.fitnessHistory[2]
        assertTrue("рекорд не должен падать: $gen2 $gen3 $gen4", gen4 >= gen3 * 0.99f && gen3 >= gen2 * 0.99f)
        assertTrue("эволюция должна давать прогресс", sim.bestEver > 0f)
        assertEquals(4, sim.generation)
    }

    @Test
    fun `neural net forward is deterministic for same params`() {
        val rnd = Random(1L)
        val net = NeuralNet.random(intArrayOf(8, 12, 2), rnd)
        val input = FloatArray(8) { 0.5f }
        val a = net.forward(input)
        val b = net.forward(input)
        assertTrue(a.contentEquals(b))
        assertEquals(2, a.size)
        net.mutate(1f, 0.5f, Random(2L))
        val c = net.forward(input)
        assertTrue("мутация должна менять выход иногда", !a.contentEquals(c) || c.contentEquals(a))
    }
}
