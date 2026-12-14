package eng.zheksendin.aiarena.race

import eng.zheksendin.aiarena.nn.NeuralNet
import java.util.Random
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

data class RaceConfig(
    val population: Int = 24,
    val maxGenTime: Float = 30f,
    val seed: Long = 777L,
    val eliteCount: Int = 4,
    val mutationRate: Float = 0.15f,
    val mutationAmount: Float = 0.45f
)

class Track(val center: FloatArray, val width: Float, val worldW: Int, val worldH: Int) {

    val length: Float
    val cells: BooleanArray
    private val gw: Int
    private val gh: Int
    private val cell = 4f

    init {
        var len = 0f
        for (i in center.indices step 2) {
            val j = (i + 2) % center.size
            len += sqrt((center[j] - center[i]) * (center[j] - center[i]) + (center[j + 1] - center[i + 1]) * (center[j + 1] - center[i + 1]))
        }
        length = len
        gw = (worldW / cell).toInt() + 1
        gh = (worldH / cell).toInt() + 1
        cells = BooleanArray(gw * gh)
        val half = width / 2f
        val reach = (half / cell).toInt() + 1
        for (i in center.indices step 2) {
            val cx = center[i]; val cy = center[i + 1]
            val cxi = (cx / cell).toInt(); val cyi = (cy / cell).toInt()
            for (dy in -reach..reach) for (dx in -reach..reach) {
                val px = (cxi + dx) * cell; val py = (cyi + dy) * cell
                if ((px - cx) * (px - cx) + (py - cy) * (py - cy) <= half * half) {
                    val gx = cxi + dx; val gy = cyi + dy
                    if (gx in 0 until gw && gy in 0 until gh) cells[gy * gw + gx] = true
                }
            }
        }
    }

    fun onTrack(x: Float, y: Float): Boolean {
        val gx = (x / cell).toInt(); val gy = (y / cell).toInt()
        if (gx < 0 || gy < 0 || gx >= gw || gy >= gh) return false
        return cells[gy * gw + gx]
    }
}

object Tracks {
    /** Замкнутая трасса: радиус модулируется синусами — детерминированная, извилистая. */
    fun circuit(worldW: Int = 1600, worldH: Int = 1000, width: Float = 78f): Track {
        val n = 140
        val cx = worldW / 2f; val cy = worldH / 2f
        val c = FloatArray(n * 2)
        val baseR = minOf(worldW, worldH) * 0.42f
        for (i in 0 until n) {
            val a = i.toFloat() / n * (Math.PI * 2).toFloat()
            val r = baseR * (1f + 0.28f * sin(3 * a + 0.7f) + 0.16f * sin(5 * a + 2.1f) + 0.10f * sin(7 * a))
            c[i * 2] = cx + r * cos(a)
            c[i * 2 + 1] = cy + r * 0.78f * sin(a)
        }
        return Track(c, width, worldW, worldH)
    }
}

class CarState(
    var x: Float, var y: Float, var angle: Float,
    var speed: Float = 0f,
    var alive: Boolean = true,
    var progress: Float = 0f,
    var lastSeg: Int = 0,
    var fitness: Float = 0f,
    var brain: NeuralNet? = null
)

class RaceSim(val cfg: RaceConfig, val track: Track = Tracks.circuit()) {

    private val rnd = Random(cfg.seed)
    private val layerSizes = intArrayOf(8, 12, 2)
    private val maxSpeed = 340f
    private val accel = 260f
    private val brake = 380f
    private val steerRate = 3.1f
    private val maxRay = 240f
    private val rayAngles = floatArrayOf(0f, 0.35f, -0.35f, 0.75f, -0.75f, 1.35f, -1.35f)

    var generation = 1
        private set
    var simTime = 0f
        private set
    var bestEver = 0f
        private set
    val cars = ArrayList<CarState>(cfg.population)
    val fitnessHistory = ArrayList<Float>()

    init {
        for (i in 0 until cfg.population) {
            cars.add(CarState(0f, 0f, 0f, brain = NeuralNet.random(layerSizes, rnd)))
        }
        placeAtStart()
    }

    private fun startPose(): Triple<Float, Float, Float> {
        val sx = track.center[0]; val sy = track.center[1]
        val nx = track.center[2]; val ny = track.center[3]
        val a = atan2(ny - sy, nx - sx)
        return Triple(sx, sy, a)
    }

    private fun placeAtStart() {
        val (sx, sy, a) = startPose()
        for (c in cars) {
            c.x = sx; c.y = sy; c.angle = a; c.speed = 0f
            c.alive = true; c.progress = 0f; c.lastSeg = 0; c.fitness = 0f
        }
        simTime = 0f
    }

    val aliveCount: Int get() = cars.count { it.alive }
    val finished: Boolean get() = aliveCount == 0 || simTime >= cfg.maxGenTime

    fun step(dt: Float) {
        if (finished) return
        simTime += dt
        for (c in cars) {
            if (!c.alive) continue
            drive(c, dt)
        }
    }

    private fun drive(c: CarState, dt: Float) {
        val input = FloatArray(8)
        for (i in rayAngles.indices) {
            input[i] = rayDistance(c.x, c.y, c.angle + rayAngles[i]) / maxRay
        }
        input[7] = c.speed / maxSpeed
        val out = c.brain!!.forward(input)
        val steer = out[0].coerceIn(-1f, 1f)
        val throttle = out[1].coerceIn(-1f, 1f)

        c.angle += steer * steerRate * (0.35f + 0.65f * c.speed / maxSpeed) * dt
        c.speed = if (throttle >= 0f) {
            (c.speed + throttle * accel * dt).coerceIn(0f, maxSpeed)
        } else {
            (c.speed + throttle * brake * dt).coerceIn(0f, maxSpeed)
        }
        c.x += cos(c.angle) * c.speed * dt
        c.y += sin(c.angle) * c.speed * dt

        if (!track.onTrack(c.x, c.y)) {
            c.alive = false
            return
        }
        val seg = nearestSegment(c.x, c.y, c.lastSeg)
        var delta = seg - c.lastSeg
        val half = track.center.size / 2 / 2
        if (delta < -half) delta += track.center.size / 2
        if (delta > half) delta -= track.center.size / 2
        c.lastSeg = seg
        c.progress += delta
        c.fitness = c.progress * (track.length / (track.center.size / 2)) + c.speed * 0.1f
        if (c.fitness > bestEver) bestEver = c.fitness
    }

    private fun rayDistance(x: Float, y: Float, angle: Float): Float {
        val dx = cos(angle) * 8f
        val dy = sin(angle) * 8f
        var px = x; var py = y
        var d = 0f
        while (d < maxRay) {
            px += dx; py += dy; d += 8f
            if (!track.onTrack(px, py)) return d
        }
        return maxRay
    }

    private fun nearestSegment(x: Float, y: Float, around: Int): Int {
        val n = track.center.size / 2
        var best = around
        var bestD = Float.MAX_VALUE
        for (k in -12..12) {
            val i = ((around + k) % n + n) % n
            val dx = track.center[i * 2] - x
            val dy = track.center[i * 2 + 1] - y
            val d = dx * dx + dy * dy
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    /** Эволюция: элита сохраняется, дети = кроссовер топ-половины + мутации. */
    fun nextGeneration() {
        if (!finished) return
        val ranked = cars.sortedByDescending { it.fitness }
        fitnessHistory.add(ranked[0].fitness)
        val (sx, sy, a) = startPose()
        val next = ArrayList<CarState>(cfg.population)
        for (i in 0 until cfg.eliteCount) {
            val e = ranked[i]
            next.add(CarState(sx, sy, a, brain = e.brain!!.copy()))
        }
        val parents = ranked.take(cfg.population / 2)
        while (next.size < cfg.population) {
            val p1 = tournament(parents)
            val p2 = tournament(parents)
            val child = NeuralNet.crossover(p1.brain!!, p2.brain!!, rnd)
            child.mutate(cfg.mutationRate, cfg.mutationAmount, rnd)
            next.add(CarState(sx, sy, a, brain = child))
        }
        cars.clear(); cars.addAll(next)
        generation++
        simTime = 0f
        for (c in cars) { c.x = sx; c.y = sy; c.angle = a; c.speed = 0f; c.alive = true; c.progress = 0f; c.lastSeg = 0; c.fitness = 0f }
    }

    private fun tournament(parents: List<CarState>): CarState {
        val a = parents[rnd.nextInt(parents.size)]
        val b = parents[rnd.nextInt(parents.size)]
        return if (a.fitness >= b.fitness) a else b
    }
}
