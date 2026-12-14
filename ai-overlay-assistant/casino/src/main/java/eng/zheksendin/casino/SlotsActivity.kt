package eng.zheksendin.casino

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import kotlin.random.Random

class SlotsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(SlotsView(this))
        window.decorView.setBackgroundColor(UI.BG_BOTTOM)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

private class SlotsView(ctx: Context) : GameView(ctx) {

    private data class Sym(val glyph: String, val pay3: Int, val weight: Int)

    private val syms = listOf(
        Sym("🍒", 8, 26),
        Sym("🍋", 8, 24),
        Sym("🔔", 12, 18),
        Sym("⭐", 15, 14),
        Sym("💎", 25, 10),
        Sym("7", 50, 8)
    )
    private val totalWeight = syms.sumBy { it.weight }

    private var w = 0f
    private var h = 0f
    private var bet = 10L
    private var spinning = false
    private var auto = false
    private var reelOffset = FloatArray(3)
    private var reelSpeed = FloatArray(3)
    private var reelStopAt = FloatArray(3)
    private var reelTime = 0f
    private var reelResult = IntArray(3)
    private var message = "ЖМИ СПИН"
    private var lastWin = 0L
    private var resultTimer = 0f
    private var autoTimer = 0f
    private val parts = Particles()

    private val btns = ArrayList<Btn>()
    private val b10 = Btn("10") { if (!spinning) bet = 10 }
    private val b50 = Btn("50") { if (!spinning) bet = 50 }
    private val b100 = Btn("100") { if (!spinning) bet = 100 }
    private val b500 = Btn("500") { if (!spinning) bet = 500 }
    private val spinBtn = Btn("СПИН") { doSpin() }
    private val autoBtn = Btn("") { auto = !auto; if (auto && !spinning) autoTimer = 0.3f }

    init {
        btns.addAll(listOf(b10, b50, b100, b500, spinBtn, autoBtn))
    }

    private fun randSym(): Int {
        var r = Random.nextInt(totalWeight)
        for (i in syms.indices) {
            r -= syms[i].weight
            if (r < 0) return i
        }
        return 0
    }

    private fun doSpin() {
        if (spinning) return
        var b = bet
        val avail = Bank.balance(context)
        if (b > avail) b = avail
        if (b <= 0) {
            Bank.add(context, 1000)
            message = "БОНУС +1000"
            return
        }
        Bank.add(context, -b)
        bet = b
        lastWin = 0
        message = ""
        reelTime = 0f
        for (i in 0..2) {
            reelSpeed[i] = 22f + i * 4f
            reelStopAt[i] = 0.9f + i * 0.8f
            reelResult[i] = randSym()
        }
        spinning = true
    }

    override fun onSizeChanged(vw: Int, vh: Int, ow: Int, oh: Int) {
        super.onSizeChanged(vw, vh, ow, oh)
        w = vw.toFloat()
        h = vh.toFloat()
        val m = w * 0.04f
        val bw = (w - m * 2 - m * 3) / 4f
        val bh = h * 0.06f
        val y = h - bh * 2.4f
        b10.place(m, y, m + bw, y + bh)
        b50.place(m + (bw + m), y, m + bw * 2 + m, y + bh)
        b100.place(m + (bw + m) * 2, y, m + bw * 3 + m * 2, y + bh)
        b500.place(m + (bw + m) * 3, y, m + bw * 4 + m * 3, y + bh)
        val y2 = h - bh * 1.1f
        spinBtn.place(w * 0.30f, y2, w * 0.70f, y2 + bh * 1.15f)
        autoBtn.place(m, y2, m + w * 0.22f, y2 + bh)
    }

    private fun evaluate() {
        val a = reelResult[0]
        val b = reelResult[1]
        val c = reelResult[2]
        val win: Long = when {
            a == b && b == c -> bet * syms[a].pay3
            a == b || b == c || a == c -> bet * 2
            else -> 0
        }
        lastWin = win
        if (win > 0) {
            Bank.add(context, win)
            message = "ВЫИГРЫШ $win"
            parts.burst(w / 2f, h * 0.40f, UI.GOLD, 40)
        } else {
            message = "НЕ ПОВЕЗЛО"
        }
        resultTimer = 1.6f
    }

    override fun update(dt: Float) {
        parts.update(dt)
        if (spinning) {
            reelTime += dt
            for (i in 0..2) {
                if (reelTime < reelStopAt[i]) {
                    reelOffset[i] += reelSpeed[i] * dt
                }
            }
            if (reelTime >= reelStopAt[2] + 0.15f) {
                spinning = false
                evaluate()
            }
        } else if (resultTimer > 0f) {
            resultTimer -= dt
            if (resultTimer <= 0f && auto) autoTimer = 0.4f
        } else if (auto) {
            autoTimer -= dt
            if (autoTimer <= 0) doSpin()
        }
    }

    private fun drawReel(c: Canvas, idx: Int, x: Float, y: Float, rw: Float, rh: Float) {
        val clip = RectF(x, y, x + rw, y + rh)
        val body = Paint(Paint.ANTI_ALIAS_FLAG)
        body.color = 0xFFF5F0E6.toInt()
        c.drawRoundRect(clip, rw * 0.14f, rw * 0.14f, body)
        c.save()
        c.clipRect(clip)
        val symbolH = rh / 3f
        val stopped = !spinning || reelTime >= reelStopAt[idx]
        val frac = if (stopped) 0f else reelOffset[idx] - reelOffset[idx].toInt().toFloat()
        val base = reelOffset[idx].toInt()
        for (k in -1..3) {
            val symIdx = if (stopped) {
                reelResult[idx]
            } else {
                ((base + k) % syms.size + syms.size) % syms.size
            }
            val sy = y + rh / 2f + (k + frac) * symbolH
            if (sy > y - symbolH * 0.5f && sy < y + rh + symbolH * 0.5f) {
                val glyphP = UI.text(rw * 0.42f, 0xFF22252F.toInt())
                UI.drawTextCentered(c, syms[symIdx].glyph, x + rw / 2f, sy, glyphP)
            }
        }
        val shade = Paint()
        shade.shader = LinearGradient(x, y, x, y + rh,
            0x66000000.toInt(), 0x00000000.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(clip.left, clip.top, clip.right, clip.top + rh * 0.3f, shade)
        val shade2 = Paint()
        shade2.shader = LinearGradient(x, y + rh, x, y,
            0x66000000.toInt(), 0x00000000.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(clip.left, clip.bottom - rh * 0.3f, clip.right, clip.bottom, shade2)
        c.restore()
        val border = Paint(Paint.ANTI_ALIAS_FLAG)
        border.style = Paint.Style.STROKE
        border.strokeWidth = UI.dp(context, 2f)
        border.color = UI.GOLD_DARK
        c.drawRoundRect(clip, rw * 0.14f, rw * 0.14f, border)
    }

    override fun drawGame(c: Canvas) {
        UI.fillBg(c, w, h)

        val title = UI.goldText(w * 0.09f)
        UI.drawTextCentered(c, "СЛОТЫ 777", w / 2f, h * 0.07f, title)
        val balP = UI.text(w * 0.035f, UI.GOLD_BRIGHT)
        c.drawText("БАНК: " + Bank.balance(context), w * 0.04f, UI.dp(context, 60f), balP)
        c.drawText("СТАВКА: " + bet, w * 0.04f, UI.dp(context, 82f), balP)

        val rw = w * 0.24f
        val rh = h * 0.30f
        val gap = w * 0.05f
        val startX = (w - rw * 3 - gap * 2) / 2f
        for (i in 0..2) {
            drawReel(c, i, startX + i * (rw + gap), h * 0.16f, rw, rh)
        }

        val payP = UI.text(w * 0.030f, UI.DIM)
        UI.drawTextCentered(c, "3×7 = x50   3×💎 = x25   3×⭐ = x15   3×🔔 = x12   3×🍒 = x8   2 одинаковых = x2",
            w / 2f, h * 0.52f, payP)

        UI.drawTextCentered(c, message, w / 2f, h * 0.60f,
            UI.text(w * 0.05f, if (lastWin > 0) UI.ACCENT else UI.WHITE))

        for (b in btns) {
            if (b === autoBtn) {
                b.label = if (auto) "АВТО ИИ: ВКЛ" else "АВТО ИИ: ВЫКЛ"
            }
            b.draw(c)
        }
        parts.draw(c)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN) {
            for (b in btns) {
                if (b.hit(e.x, e.y)) {
                    if (b === autoBtn) auto = !auto else b.action()
                    return true
                }
            }
        }
        return true
    }
}
