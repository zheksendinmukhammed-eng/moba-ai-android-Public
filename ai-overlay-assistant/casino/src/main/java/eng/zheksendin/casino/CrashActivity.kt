package eng.zheksendin.casino

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import kotlin.math.exp
import kotlin.random.Random

class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(CrashView(this))
        window.decorView.setBackgroundColor(UI.BG_BOTTOM)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

private class CrashView(ctx: Context) : GameView(ctx) {

    private enum class Phase { BET, RUN, BOOM, DONE }

    private var phase = Phase.BET
    private var w = 0f
    private var h = 0f
    private var bet = 10L
    private var t = 0f
    private var crashAt = 1.0
    private var cashedOut = false
    private var cashMult = 1.0
    private var message = "СДЕЛАЙ СТАВКУ"
    private var timer = 0f
    private var aiOn = false
    private var aiThreshold = 2.0
    private val parts = Particles()

    private val btns = ArrayList<Btn>()
    private val b10 = Btn("10") { if (phase == Phase.BET) bet = 10 }
    private val b50 = Btn("50") { if (phase == Phase.BET) bet = 50 }
    private val b100 = Btn("100") { if (phase == Phase.BET) bet = 100 }
    private val b500 = Btn("500") { if (phase == Phase.BET) bet = 500 }
    private val start = Btn("СТАРТ") { startRound() }
    private val cashout = Btn("") { doCashout() }
    private val again = Btn("ЕЩЁ РАЗ") { phase = Phase.BET; message = "СДЕЛАЙ СТАВКУ" }
    private val aiBtn = Btn("") { aiOn = !aiOn }
    private val aiMinus = Btn("-") { aiThreshold = (aiThreshold - 0.2).coerceAtLeast(1.2) }
    private val aiPlus = Btn("+") { aiThreshold = (aiThreshold + 0.2).coerceAtMost(10.0) }

    init {
        btns.addAll(listOf(b10, b50, b100, b500, start, cashout, again, aiBtn, aiMinus, aiPlus))
    }

    private fun mult(): Double = exp(0.30 * t)

    private fun startRound() {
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
        val r = Random.nextDouble()
        crashAt = (0.97 / (1.0 - r)).coerceIn(1.02, 100.0)
        t = 0f
        cashedOut = false
        cashMult = 1.0
        phase = Phase.RUN
        message = ""
    }

    private fun doCashout() {
        if (phase != Phase.RUN || cashedOut) return
        cashedOut = true
        cashMult = mult()
        val win = (bet * cashMult).toLong()
        Bank.add(context, win)
        message = "ЗАБРАЛ x" + String.format("%.2f", cashMult) + " → +" + (win - bet)
        parts.burst(w / 2f, h * 0.35f, UI.ACCENT, 40)
        phase = Phase.DONE
        timer = 2.5f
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
        start.place(w * 0.32f, y2, w * 0.68f, y2 + bh * 1.15f)
        cashout.place(w * 0.32f, y2, w * 0.68f, y2 + bh * 1.15f)
        again.place(w * 0.32f, y2, w * 0.68f, y2 + bh * 1.15f)
        val aw = w * 0.34f
        aiBtn.place(m, UI.dp(context, 84f), m + aw, UI.dp(context, 84f) + bh * 0.85f)
        aiMinus.place(m + aw + m, UI.dp(context, 84f), m + aw + m + bw * 0.6f, UI.dp(context, 84f) + bh * 0.85f)
        aiPlus.place(m + aw + m * 2 + bw * 0.6f, UI.dp(context, 84f), m + aw * 2 + m * 2 + bw * 0.6f, UI.dp(context, 84f) + bh * 0.85f)
    }

    override fun update(dt: Float) {
        parts.update(dt)
        when (phase) {
            Phase.RUN -> {
                t += dt
                if (!cashedOut && aiOn && mult() >= aiThreshold) {
                    doCashout()
                } else if (mult() >= crashAt) {
                    phase = Phase.BOOM
                    timer = 1.6f
                    message = if (cashedOut) "ВЗРЫВ x" + String.format("%.2f", crashAt) + " — ТЫ УСПЕЛ" else "ВЗРЫВ НА x" + String.format("%.2f", crashAt) + " — ПРОИГРЫШ"
                    parts.burst(w / 2f, h * 0.35f, UI.DANGER, 50)
                }
            }
            Phase.BOOM -> {
                timer -= dt
                if (timer <= 0) { phase = Phase.DONE; timer = 2.0f }
            }
            Phase.DONE -> {
                timer -= dt
                if (timer <= 0) {
                    phase = Phase.BET
                    message = "СДЕЛАЙ СТАВКУ"
                }
            }
            else -> {}
        }
    }

    override fun drawGame(c: Canvas) {
        UI.fillBg(c, w, h)

        val title = UI.text(w * 0.055f, UI.GOLD_BRIGHT)
        UI.drawTextCentered(c, "КРЭШ", w / 2f, h * 0.05f, title)
        val balP = UI.text(w * 0.035f, UI.GOLD_BRIGHT)
        c.drawText("БАНК: " + Bank.balance(context), w * 0.04f, UI.dp(context, 30f), balP)
        if (phase == Phase.BET) {
            c.drawText("СТАВКА: " + bet, w * 0.04f, UI.dp(context, 52f), balP)
        }

        val graphTop = h * 0.12f
        val graphBottom = h * 0.62f
        val graph = RectF(w * 0.04f, graphTop, w * 0.96f, graphBottom)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        bg.color = 0xFF0D1220.toInt()
        c.drawRoundRect(graph, w * 0.04f, w * 0.04f, bg)
        val grid = Paint()
        grid.color = 0x22FFFFFF.toInt()
        grid.strokeWidth = UI.dp(context, 1f)
        for (k in 1..4) {
            val gy = graphBottom - (graphBottom - graphTop) * k / 5f
            c.drawLine(graph.left, gy, graph.right, gy, grid)
        }

        val m = mult().toFloat()
        if (phase == Phase.RUN || phase == Phase.BOOM) {
            val path = Path()
            val n = 40
            var maxY = 1.2f
            for (i in 0..n) {
                val tt = t * i / n
                val mm = exp(0.30 * tt).toFloat()
                if (mm > maxY) maxY = mm
            }
            for (i in 0..n) {
                val tt = t * i / n
                val mm = exp(0.30 * tt).toFloat()
                val px = graph.left + (graph.width()) * i / n
                val py = graphBottom - (graphBottom - graphTop) * (mm / maxY).coerceIn(0f, 1f) * 0.88f
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            val line = Paint(Paint.ANTI_ALIAS_FLAG)
            line.style = Paint.Style.STROKE
            line.strokeWidth = UI.dp(context, 4f)
            line.color = if (phase == Phase.BOOM) UI.DANGER else UI.ACCENT
            c.drawPath(path, line)
        }

        val multP = UI.goldText(w * 0.13f)
        val mCol = when {
            phase == Phase.BOOM -> UI.DANGER
            cashedOut -> UI.ACCENT
            else -> UI.GOLD_BRIGHT
        }
        multP.color = mCol
        UI.drawTextCentered(c, "x" + String.format("%.2f", if (phase == Phase.BOOM) crashAt.toFloat() else m),
            w / 2f, h * 0.33f, multP)

        UI.drawTextCentered(c, message, w / 2f, h * 0.68f, UI.text(w * 0.042f, UI.WHITE))

        UI.drawTextCentered(c, if (aiOn) "ИИ: АВТО-ВЫВОД x" + String.format("%.1f", aiThreshold) else "ИИ: ВЫКЛ",
            aiBtn.rect.centerX(), aiBtn.rect.centerY(),
            UI.text(aiBtn.rect.height() * 0.34f, if (aiOn) UI.ACCENT else UI.DIM))
        UI.drawTextCentered(c, "ПОРОГ", aiMinus.rect.centerX() - aiMinus.rect.width(), aiBtn.rect.centerY(), UI.text(w * 0.03f, UI.DIM))

        cashout.label = "ЗАБРАТЬ x" + String.format("%.2f", m)
        cashout.visible = phase == Phase.RUN
        start.visible = phase == Phase.BET
        again.visible = phase == Phase.DONE || phase == Phase.BOOM
        b10.visible = phase == Phase.BET
        b50.visible = phase == Phase.BET
        b100.visible = phase == Phase.BET
        b500.visible = phase == Phase.BET

        for (b in btns) {
            if (b === aiBtn) { aiBtn.enabled = true }
            b.draw(c)
        }
        parts.draw(c)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN) {
            for (b in btns) {
                if (b.hit(e.x, e.y)) {
                    if (b === aiBtn) aiOn = !aiOn else b.action()
                    return true
                }
            }
        }
        return true
    }
}
