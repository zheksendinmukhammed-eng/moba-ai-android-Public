package eng.zheksendin.aiarena.arena

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.min

class ArenaView(context: Context) : View(context) {

    val sim = ArenaSim(ArenaConfig())
    var speed = 1f
    private var lastNanos = 0L
    private var endPause = 0f

    private val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(240, 92, 92) }
    private val bluePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(92, 150, 255) }
    private val deadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(64, 66, 76) }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.WHITE
    }
    private val attackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.YELLOW
    }
    private val hitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 210, 80) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 34f
        isFakeBoldText = true
    }
    private val subPaint = Paint(textPaint).apply { textSize = 26f; color = Color.rgb(180, 186, 200) }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastNanos = 0L
        postInvalidateOnAnimation()
    }

    fun skipBattle() {
        if (sim.finished) sim.evolve()
        else {
            for (f in sim.fighters) f.hp = 0f
            sim.step(0f)
            sim.evolve()
        }
        endPause = 0f
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        if (lastNanos != 0L) {
            var dt = (now - lastNanos) / 1_000_000_000f
            if (dt > 0.05f) dt = 0.05f
            if (sim.finished) {
                endPause += dt
                if (endPause >= 1.2f) {
                    sim.evolve()
                    endPause = 0f
                }
            } else {
                val simDt = dt * speed
                val steps = 1 + ((speed - 1f).toInt().coerceAtLeast(0))
                repeat(steps) { sim.step(simDt / steps) }
            }
        }
        lastNanos = now

        canvas.drawColor(Color.rgb(16, 18, 24))
        val w = width.toFloat(); val h = height.toFloat()
        val scale = min(w / 1000f, (h - 90f) / 600f)
        val ox = (w - 1000f * scale) / 2f
        val oy = 90f + (h - 90f - 600f * scale) / 2f
        canvas.save()
        canvas.translate(ox, oy)
        canvas.scale(scale, scale)

        for (f in sim.fighters) {
            if (f.hp <= 0f) {
                canvas.drawCircle(f.x, f.y, 6f, deadPaint)
                continue
            }
            canvas.drawCircle(f.x, f.y, 14f, if (f.team == 0) redPaint else bluePaint)
            ringPaint.color = if (f.hp > 50f) Color.WHITE else Color.YELLOW
            canvas.drawCircle(f.x, f.y, 20f, ringPaint)
            if (f.attacking) {
                val e = sim.fighters.firstOrNull { o -> o.team != f.team && o.hp > 0f &&
                    (o.x - f.x) * (o.x - f.x) + (o.y - f.y) * (o.y - f.y) < 46f * 46f }
                if (e != null) canvas.drawLine(f.x, f.y, e.x, e.y, attackPaint)
            }
        }
        for (hit in sim.hits) {
            hitPaint.alpha = (hit.life / 0.35f * 255).toInt().coerceIn(0, 255)
            canvas.drawCircle(hit.x, hit.y, 6f + (0.35f - hit.life) * 30f, hitPaint)
        }
        canvas.restore()

        var y = 44f
        canvas.drawText("БОЙ ${sim.battles + 1}", 24f, y, textPaint)
        y += 34f
        val redAlive = sim.fighters.count { it.team == 0 && it.hp > 0f }
        val blueAlive = sim.fighters.count { it.team == 1 && it.hp > 0f }
        canvas.drawText("Красные $redAlive : $blueAlive Синие    ${"%.0f".format(sim.battleTime)}с", 24f, y, subPaint)
        y += 34f
        canvas.drawText("Счёт: красные ${sim.redWins} — ${sim.blueWins} синие (ничьих ${sim.draws})", 24f, y, subPaint)
        if (sim.finished) {
            canvas.drawText(sim.lastResult, w / 2f - 160f, h / 2f, textPaint)
        }
        if (speed != 1f) canvas.drawText("x${speed.toInt()}", w - 100f, h - 20f, textPaint)
        postInvalidateOnAnimation()
    }
}
