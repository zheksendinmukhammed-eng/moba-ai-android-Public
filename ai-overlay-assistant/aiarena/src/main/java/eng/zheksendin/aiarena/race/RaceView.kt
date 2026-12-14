package eng.zheksendin.aiarena.race

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class RaceView(context: Context) : View(context) {

    val sim = RaceSim(RaceConfig())
    var speed = 1f

    private var lastNanos = 0L
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(42, 46, 56)
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val edgePaint = Paint(trackPaint).apply {
        color = Color.rgb(90, 96, 112)
        strokeWidth = 3f
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(70, 74, 88)
        strokeWidth = 2f
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(12f, 14f), 0f)
    }
    private val carPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val deadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(70, 74, 82) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 34f
        isFakeBoldText = true
    }
    private val subPaint = Paint(textPaint).apply { textSize = 26f; color = Color.rgb(180, 186, 200) }
    private val historyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(80, 220, 140)
        strokeWidth = 3f
    }
    private val path = Path()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastNanos = 0L
        postInvalidateOnAnimation()
    }

    fun skipGeneration() {
        if (sim.finished) sim.nextGeneration()
        else {
            for (c in sim.cars) c.alive = false
            sim.step(0f)
            sim.nextGeneration()
        }
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        if (lastNanos != 0L) {
            var dt = (now - lastNanos) / 1_000_000_000f
            if (dt > 0.05f) dt = 0.05f
            val simDt = dt * speed
            val steps = 1 + ((speed - 1f).toInt().coerceAtLeast(0))
            repeat(steps) { sim.step(simDt / steps) }
            if (sim.finished) sim.nextGeneration()
        }
        lastNanos = now

        canvas.drawColor(Color.rgb(18, 20, 26))
        val w = width.toFloat(); val h = height.toFloat()
        val scale = min(w / sim.track.worldW, h / sim.track.worldH)
        val ox = (w - sim.track.worldW * scale) / 2f
        val oy = (h - sim.track.worldH * scale) / 2f
        canvas.save()
        canvas.translate(ox, oy)
        canvas.scale(scale, scale)

        path.reset()
        val c = sim.track.center
        path.moveTo(c[0], c[1])
        for (i in 2 until c.size step 2) path.lineTo(c[i], c[i + 1])
        path.close()
        trackPaint.strokeWidth = sim.track.width
        canvas.drawPath(path, trackPaint)
        edgePaint.strokeWidth = 3f / scale
        canvas.drawPath(path, edgePaint)
        linePaint.strokeWidth = 2f / scale
        canvas.drawPath(path, linePaint)

        val bestF = sim.cars.maxOfOrNull { if (it.alive) it.fitness else -1f } ?: -1f
        for (car in sim.cars) {
            if (!car.alive) {
                canvas.drawCircle(car.x, car.y, 4f, deadPaint)
                continue
            }
            val isBest = car.fitness >= bestF
            carPaint.color = if (isBest) Color.rgb(80, 230, 150) else Color.rgb(90, 170, 255)
            val s = 9f
            val ca = cos(car.angle); val sa = sin(car.angle)
            val p = Path()
            p.moveTo(car.x + ca * s * 1.6f, car.y + sa * s * 1.6f)
            p.lineTo(car.x - ca * s - sa * s, car.y - sa * s + ca * s)
            p.lineTo(car.x - ca * s + sa * s, car.y - sa * s - ca * s)
            p.close()
            canvas.drawPath(p, carPaint)
        }
        canvas.restore()

        var x = 24f; var y = 44f
        canvas.drawText("ПОКОЛЕНИЕ ${sim.generation}", x, y, textPaint)
        y += 34f
        canvas.drawText("Живых: ${sim.aliveCount}/${sim.cfg.population}   Рекорд: ${fmt(sim.bestEver)}", x, y, subPaint)
        drawHistory(canvas, w - 260f, 24f, 236f, 70f)
        if (speed != 1f) {
            canvas.drawText("x${speed.toInt()}", w - 100f, h - 30f, textPaint)
        }
        postInvalidateOnAnimation()
    }

    private fun drawHistory(canvas: Canvas, x: Float, y: Float, w: Float, h: Float) {
        val hist = sim.fitnessHistory
        if (hist.size < 2) return
        val max = hist.max()
        val n = min(hist.size, 40)
        path.reset()
        for (i in 0 until n) {
            val v = hist[hist.size - n + i] / max
            val px = x + i.toFloat() / (n - 1) * w
            val py = y + h - v * h
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        canvas.drawPath(path, historyPaint)
    }

    private fun fmt(v: Float): String {
        val m = (v / 10).toInt()
        return "${m}м"
    }
}
