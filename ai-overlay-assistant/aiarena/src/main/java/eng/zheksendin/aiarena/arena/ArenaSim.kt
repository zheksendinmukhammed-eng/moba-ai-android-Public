package eng.zheksendin.aiarena.arena

import eng.zheksendin.aiarena.nn.NeuralNet
import java.util.Random
import kotlin.math.sqrt

data class ArenaConfig(
    val teamSize: Int = 5,
    val seed: Long = 4242L,
    val battleTimeout: Float = 45f,
    val mutationRate: Float = 0.2f,
    val mutationAmount: Float = 0.5f
)

class Fighter(
    val team: Int,
    var x: Float, var y: Float,
    var hp: Float = 100f,
    var cooldown: Float = 0f,
    var facing: Float = 0f,
    var moveX: Float = 0f, var moveY: Float = 0f,
    var attacking: Boolean = false,
    var kills: Int = 0,
    var brain: NeuralNet
)

data class FloatHit(val x: Float, val y: Float, var life: Float = 0.35f)

/**
 * Бой двух команд нейро-бойцов. Каждый боец видит ближайшего врага и союзника,
 * решает куда двигаться и когда бить. Победившая команда эволюционирует.
 */
class ArenaSim(val cfg: ArenaConfig) {

    private val rnd = Random(cfg.seed)
    private val layerSizes = intArrayOf(6, 10, 3)
    private val worldW = 1000f
    private val worldH = 600f
    private val speed = 110f
    private val range = 46f
    private val damage = 14f
    private val cooldownMax = 0.7f

    val fighters = ArrayList<Fighter>(cfg.teamSize * 2)
    val hits = ArrayList<FloatHit>()
    var battleTime = 0f
        private set
    var battles = 0
        private set
    var redWins = 0
        private set
    var blueWins = 0
        private set
    var draws = 0
        private set
    var finished = false
        private set
    var lastResult = ""
        private set

    init {
        resetTeams(true)
    }

    private fun randomPos(team: Int): Pair<Float, Float> {
        val x = if (team == 0) 80f + rnd.nextFloat() * 220f else worldW - 300f + rnd.nextFloat() * 220f
        val y = 60f + rnd.nextFloat() * (worldH - 120f)
        return Pair(x, y)
    }

    private fun resetTeams(randomBrains: Boolean) {
        fighters.clear(); hits.clear()
        for (t in 0..1) {
            for (i in 0 until cfg.teamSize) {
                val (x, y) = randomPos(t)
                val brain = if (randomBrains) NeuralNet.random(layerSizes, rnd) else null
                fighters.add(Fighter(t, x, y, brain = brain ?: NeuralNet.random(layerSizes, rnd)))
            }
        }
        battleTime = 0f
        finished = false
    }

    fun startNextBattle(brainPool: List<NeuralNet>? = null) {
        fighters.clear(); hits.clear()
        for (t in 0..1) {
            for (i in 0 until cfg.teamSize) {
                val (x, y) = randomPos(t)
                val brain = if (brainPool != null && brainPool.size >= cfg.teamSize * 2) {
                    brainPool[t * cfg.teamSize + i].copy()
                } else NeuralNet.random(layerSizes, rnd)
                fighters.add(Fighter(t, x, y, brain = brain))
            }
        }
        battleTime = 0f
        finished = false
    }

    fun step(dt: Float) {
        if (finished) return
        battleTime += dt
        for (f in fighters) {
            if (f.hp <= 0f) continue
            act(f, dt)
        }
        val hitIter = hits.iterator()
        while (hitIter.hasNext()) {
            val h = hitIter.next()
            h.life -= dt
            if (h.life <= 0f) hitIter.remove()
        }
        val redAlive = fighters.count { it.team == 0 && it.hp > 0f }
        val blueAlive = fighters.count { it.team == 1 && it.hp > 0f }
        if (redAlive == 0 || blueAlive == 0 || battleTime >= cfg.battleTimeout) {
            finishBattle()
        }
    }

    private fun act(f: Fighter, dt: Float) {
        val enemy = nearest(f, enemyOnly = true) ?: return
        val ally = nearest(f, enemyOnly = false)
        val dx = enemy.x - f.x
        val dy = enemy.y - f.y
        val dist = sqrt(dx * dx + dy * dy)
        val input = floatArrayOf(
            dx / 400f, dy / 400f, dist / 600f,
            f.hp / 100f, enemy.hp / 100f,
            (ally?.let { sqrt((it.x - f.x) * (it.x - f.x) + (it.y - f.y) * (it.y - f.y)) } ?: 600f) / 600f
        )
        val out = f.brain.forward(input)
        var mx = out[0].coerceIn(-1f, 1f)
        var my = out[1].coerceIn(-1f, 1f)
        val m = sqrt(mx * mx + my * my)
        if (m > 1f) { mx /= m; my /= m }
        f.moveX = mx; f.moveY = my
        f.x = (f.x + mx * speed * dt).coerceIn(12f, worldW - 12f)
        f.y = (f.y + my * speed * dt).coerceIn(12f, worldH - 12f)
        f.facing = if (m > 0.05f) Math.atan2(my.toDouble(), mx.toDouble()).toFloat() else f.facing

        f.cooldown -= dt
        f.attacking = false
        val wantAttack = out[2] > 0f
        if (wantAttack && dist <= range && f.cooldown <= 0f) {
            f.attacking = true
            f.cooldown = cooldownMax
            enemy.hp -= damage
            hits.add(FloatHit(enemy.x, enemy.y))
            if (enemy.hp <= 0f) f.kills++
        }
    }

    private fun nearest(f: Fighter, enemyOnly: Boolean): Fighter? {
        var best: Fighter? = null
        var bestD = Float.MAX_VALUE
        for (o in fighters) {
            if (o === f || o.hp <= 0f) continue
            if (enemyOnly == (o.team == f.team)) continue
            val d = (o.x - f.x) * (o.x - f.x) + (o.y - f.y) * (o.y - f.y)
            if (d < bestD) { bestD = d; best = o }
        }
        return best
    }

    private fun finishBattle() {
        finished = true
        battles++
        val redHp = fighters.filter { it.team == 0 }.sumOf { it.hp.toDouble() }.toFloat()
        val blueHp = fighters.filter { it.team == 1 }.sumOf { it.hp.toDouble() }.toFloat()
        lastResult = when {
            redAlive() == 0 && blueAlive() > 0 -> { blueWins++; "Синие уничтожили красных" }
            blueAlive() == 0 && redAlive() > 0 -> { redWins++; "Красные уничтожили синих" }
            battleTime >= cfg.battleTimeout && redHp > blueHp -> { redWins++; "Красные впереди по HP" }
            battleTime >= cfg.battleTimeout && blueHp > redHp -> { blueWins++; "Синие впереди по HP" }
            else -> { draws++; "Ничья" }
        }
    }

    private fun redAlive() = fighters.count { it.team == 0 && it.hp > 0f }
    private fun blueAlive() = fighters.count { it.team == 1 && it.hp > 0f }

    /** Эволюция: мозги победителей переходят в следующую битву с мутациями. */
    fun evolve() {
        if (!finished) return
        val redWon = redWins > 0 && fighters.count { it.team == 0 && it.hp > 0f } >= fighters.count { it.team == 1 && it.hp > 0f }
        val winnerTeam = when {
            lastResult.startsWith("Красные") -> 0
            lastResult.startsWith("Синие") -> 1
            else -> if (redWon) 0 else 1
        }
        val winners = fighters.filter { it.team == winnerTeam && it.hp > 0f }.ifEmpty { fighters.filter { it.team == winnerTeam } }
        val pool = ArrayList<NeuralNet>()
        for (i in 0 until cfg.teamSize) pool.add(winners[i % winners.size].brain.copy())
        for (i in 0 until cfg.teamSize) {
            val b = winners[i % winners.size].brain.copy()
            b.mutate(cfg.mutationRate, cfg.mutationAmount, rnd)
            pool.add(b)
        }
        startNextBattle(pool)
    }
}
