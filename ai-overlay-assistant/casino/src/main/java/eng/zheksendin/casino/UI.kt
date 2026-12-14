package eng.zheksendin.casino

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface

object UI {
    val GOLD = 0xFFE8C15A.toInt()
    val GOLD_BRIGHT = 0xFFFFE08A.toInt()
    val GOLD_DARK = 0xFF8A6A1F.toInt()
    val BG_TOP = 0xFF131A2E.toInt()
    val BG_BOTTOM = 0xFF05070D.toInt()
    val FELT = 0xFF0E6B3A.toInt()
    val FELT_DARK = 0xFF07401F.toInt()
    val RED = 0xFFD63A3A.toInt()
    val CARD_RED = 0xFFD23A4E.toInt()
    val DARK = 0xFF1B1E27.toInt()
    val GREEN = 0xFF1FA05A.toInt()
    val WHITE = 0xFFF5F5F5.toInt()
    val DIM = 0xFF9AA3B5.toInt()
    val ACCENT = 0xFF00E5B0.toInt()
    val DANGER = 0xFFFF5252.toInt()

    fun dp(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.density

    fun fillBg(c: Canvas, w: Float, h: Float) {
        val p = Paint()
        p.shader = LinearGradient(0f, 0f, w * 0.3f, h, BG_TOP, BG_BOTTOM, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
    }

    fun goldText(size: Float, bold: Boolean = true): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = GOLD
        p.textSize = size
        p.textAlign = Paint.Align.CENTER
        p.isFakeBoldText = bold
        p.typeface = Typeface.DEFAULT_BOLD
        return p
    }

    fun text(size: Float, color: Int, align: Paint.Align = Paint.Align.CENTER): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = color
        p.textSize = size
        p.textAlign = align
        return p
    }

    fun drawTextCentered(c: Canvas, s: String, cx: Float, cy: Float, p: Paint) {
        val fm = p.fontMetrics
        c.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, p)
    }

    fun chipColors(value: Long): Int = when {
        value >= 500 -> 0xFF9B30D9.toInt()
        value >= 100 -> 0xFF151515.toInt()
        value >= 50 -> 0xFF1FA05A.toInt()
        value >= 10 -> 0xFF1E5FD6.toInt()
        else -> 0xFFD63A3A.toInt()
    }

    fun drawChip(c: Canvas, cx: Float, cy: Float, r: Float, value: Long) {
        val base = Paint(Paint.ANTI_ALIAS_FLAG)
        base.shader = RadialGradient(cx, cy, r, cx - r * 0.3f, cy - r * 0.3f,
            intArrayOf(lighten(chipColors(value), 0.35f), chipColors(value), darken(chipColors(value), 0.35f)),
            null, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, base)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG)
        edge.style = Paint.Style.STROKE
        edge.strokeWidth = r * 0.16f
        edge.color = 0xFFF2F2F2.toInt()
        c.drawCircle(cx, cy, r * 0.92f, edge)
        val stripes = Paint(Paint.ANTI_ALIAS_FLAG)
        stripes.style = Paint.Style.STROKE
        stripes.strokeWidth = r * 0.16f
        stripes.color = 0xFFFFFFFF.toInt()
        for (i in 0 until 6) {
            val a = Math.toRadians((i * 60).toDouble())
            c.drawArc(cx - r * 0.92f, cy - r * 0.92f, cx + r * 0.92f, cy + r * 0.92f,
                Math.toDegrees(a).toFloat() - 8f, 16f, false, stripes)
        }
        val inner = Paint(Paint.ANTI_ALIAS_FLAG)
        inner.color = 0x66000000
        c.drawCircle(cx, cy, r * 0.55f, inner)
        val t = text(r * 0.52f, WHITE)
        drawTextCentered(c, if (value >= 1000) "${value / 1000}K" else "$value", cx, cy, t)
    }

    fun lighten(color: Int, f: Float): Int {
        val r = (color shr 16 and 0xFF) + ((255 - (color shr 16 and 0xFF)) * f).toInt()
        val g = (color shr 8 and 0xFF) + ((255 - (color shr 8 and 0xFF)) * f).toInt()
        val b = (color and 0xFF) + ((255 - (color and 0xFF)) * f).toInt()
        return 0xFF000000.toInt() or (r.coerceAtMost(255) shl 16) or (g.coerceAtMost(255) shl 8) or b.coerceAtMost(255)
    }

    fun darken(color: Int, f: Float): Int {
        val r = ((color shr 16 and 0xFF) * (1 - f)).toInt()
        val g = ((color shr 8 and 0xFF) * (1 - f)).toInt()
        val b = ((color and 0xFF) * (1 - f)).toInt()
        return 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
    }

    fun drawCard(c: Canvas, x: Float, y: Float, w: Float, h: Float, card: Card?, faceDown: Boolean) {
        val rect = RectF(x, y, x + w, y + h)
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
        shadow.color = 0x55000000
        c.drawRoundRect(rect.translate2(4f, 6f), w * 0.12f, w * 0.12f, shadow)
        val body = Paint(Paint.ANTI_ALIAS_FLAG)
        if (card == null || faceDown) {
            body.shader = LinearGradient(x, y, x + w, y + h, 0xFF233A6B.toInt(), 0xFF101B36.toInt(), Shader.TileMode.CLAMP)
            c.drawRoundRect(rect, w * 0.12f, w * 0.12f, body)
            val border = Paint(Paint.ANTI_ALIAS_FLAG)
            border.style = Paint.Style.STROKE
            border.strokeWidth = w * 0.05f
            border.color = GOLD_DARK
            c.drawRoundRect(rect, w * 0.12f, w * 0.12f, border)
            val inner = RectF(x + w * 0.14f, y + h * 0.06f, x + w * 0.86f, y + h * 0.94f)
            val ip = Paint(Paint.ANTI_ALIAS_FLAG)
            ip.style = Paint.Style.STROKE
            ip.strokeWidth = w * 0.03f
            ip.color = 0x66E8C15A
            c.drawRoundRect(inner, w * 0.08f, w * 0.08f, ip)
            val star = goldText(w * 0.34f)
            drawTextCentered(c, "♦", x + w / 2f, y + h / 2f, star)
        } else {
            body.color = WHITE
            c.drawRoundRect(rect, w * 0.12f, w * 0.12f, body)
            val col = if (card.isRed) CARD_RED else 0xFF22252F.toInt()
            val small = text(w * 0.24f, col, Paint.Align.LEFT)
            c.drawText(card.label, x + w * 0.09f, y + h * 0.24f, small)
            c.drawText(card.suitChar, x + w * 0.09f, y + h * 0.46f, small)
            val big = text(w * 0.52f, col)
            drawTextCentered(c, card.suitChar, x + w * 0.58f, y + h * 0.68f, big)
        }
    }

    private fun RectF.translate2(dx: Float, dy: Float): RectF = RectF(left + dx, top + dy, right + dx, bottom + dy)
}

class Btn(var label: String, val action: () -> Unit) {
    val rect = RectF()
    var enabled = true
    var baseColor = UI.DARK
    var textColor = UI.WHITE
    var visible = true

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG)

    fun place(l: Float, t: Float, r: Float, b: Float) {
        rect.set(l, t, r, b)
    }

    fun draw(c: Canvas) {
        if (!visible) return
        val rad = rect.height() / 2.4f
        fill.color = if (enabled) baseColor else 0xFF23283A.toInt()
        c.drawRoundRect(rect, rad, rad, fill)
        border.style = Paint.Style.STROKE
        border.strokeWidth = rect.height() * 0.055f
        border.color = if (enabled) UI.GOLD else 0xFF3A4157.toInt()
        c.drawRoundRect(rect, rad, rad, border)
        txt.color = if (enabled) textColor else 0xFF6B7288.toInt()
        txt.isFakeBoldText = true
        txt.textAlign = Paint.Align.CENTER
        txt.textSize = rect.height() * 0.42f
        UI.drawTextCentered(c, label, rect.centerX(), rect.centerY(), txt)
    }

    fun hit(x: Float, y: Float): Boolean = visible && enabled && rect.contains(x, y)
}

class Particles {
    private class P(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val color: Int, val r: Float)
    private val ps = ArrayList<P>()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    fun burst(x: Float, y: Float, color: Int, n: Int = 30) {
        for (i in 0 until n) {
            val a = Math.random() * Math.PI * 2
            val sp = 150.0 + Math.random() * 550.0
            ps.add(P(x, y, (Math.cos(a) * sp).toFloat(), (Math.sin(a) * sp).toFloat() - 250.0.toFloat(),
                0.8f + Math.random().toFloat() * 0.6f, color, 3f + Math.random().toFloat() * 6f))
        }
    }

    fun update(dt: Float) {
        val it = ps.iterator()
        while (it.hasNext()) {
            val q = it.next()
            q.life -= dt
            if (q.life <= 0f) { it.remove(); continue }
            q.x += q.vx * dt
            q.y += q.vy * dt
            q.vy += 1000f * dt
        }
    }

    fun draw(c: Canvas) {
        for (q in ps) {
            p.color = q.color
            p.alpha = (255f * q.life.coerceIn(0f, 1f)).toInt()
            c.drawCircle(q.x, q.y, q.r, p)
        }
        p.alpha = 255
    }
}

object Bank {
    private const val PREF = "casino_bank"

    fun balance(ctx: Context): Long = ctx.getSharedPreferences(PREF, 0).getLong("balance", 1000L)

    fun add(ctx: Context, delta: Long): Long {
        val sp = ctx.getSharedPreferences(PREF, 0)
        val b = (sp.getLong("balance", 1000L) + delta).coerceAtLeast(0L)
        sp.edit().putLong("balance", b).apply()
        return b
    }
}

abstract class GameView(ctx: Context) : android.view.View(ctx) {
    private var last = 0L

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0.016f else ((now - last) / 1_000_000_000.0).toFloat()
        last = now
        update(if (dt > 0.05f) 0.05f else dt)
        drawGame(c)
        postInvalidateOnAnimation()
    }

    abstract fun update(dt: Float)
    abstract fun drawGame(c: Canvas)
}
