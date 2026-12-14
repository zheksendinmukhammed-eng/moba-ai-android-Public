package eng.zheksendin.casino

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import kotlin.random.Random

class RouletteActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(RouletteView(this))
        window.decorView.setBackgroundColor(UI.BG_BOTTOM)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

private class RouletteView(ctx: Context) : GameView(ctx) {

    private enum class Phase { BET, SPIN, RESULT }

    private var phase = Phase.BET
    private var w = 0f
    private var h = 0f
    private var wheelAngle = 0f
    private var spinT = 0f
    private val spinDur = 5.5f
    private var a0 = 0f
    private var wheelTarget = 0f
    private var pocketIndex = 0
    private var resultNum = 0
    private var resultTimer = 0f
    private val parts = Particles()

    private val bets = HashMap<String, Long>()
    private var numSel = -1
    private var totalBet = 0L
    private var lastWin = 0L
    private var message = "ДЕЛАЙ СТАВКИ"
    private var aiOn = false

    private val btns = ArrayList<Btn>()
    private val chip10 = Btn("+10") { if (phase == Phase.BET) place("pending", 10) }
    private val chip50 = Btn("+50") { if (phase == Phase.BET) place("pending", 50) }
    private val chip100 = Btn("+100") { if (phase == Phase.BET) place("pending", 100) }
    private val spin = Btn("КРУТИТЬ") { startSpin() }
    private val clear = Btn("СБРОС") { if (phase == Phase.BET) { Bank.add(context, totalBet); bets.clear(); totalBet = 0 } }
    private val aiBtn = Btn("") { aiOn = !aiOn }
    private val again = Btn("ЕЩЁ РАЗ") { newRound() }

    private class OutBet(val label: String, val type: String)

    private val outBets = listOf(
        OutBet("1-18", "low"), OutBet("ЧЁТ", "even"), OutBet("КРАС", "red"), OutBet("1-12", "d1"),
        OutBet("19-36", "high"), OutBet("НЕЧ", "odd"), OutBet("ЧЁРН", "black"), OutBet("13-24", "d2"),
        OutBet("25-36", "d3")
    )
    private val outRects = ArrayList<RectF>()
    private val numRects = ArrayList<RectF>()

    private var pending = 0L
    private var selType = "red"

    init {
        btns.addAll(listOf(chip10, chip50, chip100, spin, clear, aiBtn, again))
    }

    private fun place(type: String, amt: Long) {
        pending += amt
    }

    private fun newRound() {
        phase = Phase.BET
        bets.clear()
        totalBet = 0
        pending = 0
        lastWin = 0
        message = "ДЕЛАЙ СТАВКИ"
        if (Bank.balance(context) <= 0) {
            Bank.add(context, 1000)
            message = "БОНУС +1000"
        }
    }

    private fun startSpin() {
        val avail = Bank.balance(context)
        var betTotal = pending
        if (betTotal <= 0 && aiOn) betTotal = 50
        if (betTotal <= 0) return
        if (betTotal > avail) betTotal = avail
        Bank.add(context, -betTotal)
        bets.clear()
        if (aiOn) {
            bets["red"] = (bets["red"] ?: 0) + betTotal / 2
            bets["black"] = (bets["black"] ?: 0) + betTotal / 2
        }
        if (pending > 0) {
            if (numSel >= 0) bets["n$numSel"] = (bets["n$numSel"] ?: 0) + pending
            else bets[selType] = (bets[selType] ?: 0) + pending
        }
        totalBet = betTotal
        pending = 0
        pocketIndex = Random.nextInt(37)
        resultNum = Roulette.ORDER[pocketIndex]
        a0 = wheelAngle
        wheelTarget = a0 + 1440f + Random.nextFloat() * 360f
        spinT = 0f
        phase = Phase.SPIN
        message = ""
    }

    private fun easeOutCubic(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)
    private fun easeOutQuart(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t) * (1f - t)

    private fun ballAngle(): Float {
        val t = (spinT / spinDur).coerceIn(0f, 1f)
        val pocketAngle = pocketIndex * (360f / 37f) + (360f / 37f) / 2f
        return wheelTarget + pocketAngle - 1440f * (1f - easeOutQuart(t))
    }

    private fun resolve() {
        var win = 0L
        for ((type, amt) in bets) {
            win += Roulette.payout(resultNum, type, amt)
        }
        lastWin = win
        if (win > 0) {
            Bank.add(context, win)
            parts.burst(w / 2f, h * 0.30f, UI.GOLD, 50)
            message = "ВЫПАЛО $resultNum — ВЫИГРЫШ $win"
        } else {
            message = "ВЫПАЛО $resultNum — ПРОИГРЫШ"
        }
        phase = Phase.RESULT
        resultTimer = 3.2f
    }

    override fun onSizeChanged(vw: Int, vh: Int, ow: Int, oh: Int) {
        super.onSizeChanged(vw, vh, ow, oh)
        w = vw.toFloat()
        h = vh.toFloat()
        outRects.clear()
        numRects.clear()
        val m = w * 0.04f
        val ow2 = (w - m * 2 - m * 2) / 3f
        val oh2 = h * 0.055f
        val yBase = h * 0.845f
        for (i in outBets.indices) {
            val col = i % 3
            val row = i / 3
            outRects.add(RectF(m + col * (ow2 + m), yBase + row * (oh2 + m * 0.6f),
                m + ow2 + col * (ow2 + m), yBase + oh2 + row * (oh2 + m * 0.6f)))
        }
        val thirdRowY = yBase + 3 * (oh2 + m * 0.6f)
        val cw = (w - m * 2 - m) / 2f
        chip10.place(m, thirdRowY, m + cw, thirdRowY + oh2)
        chip50.place(m + cw + m, thirdRowY, m + cw * 2 + m, thirdRowY + oh2)
        val fourthRowY = thirdRowY + oh2 + m * 0.6f
        chip100.place(m, fourthRowY, m + cw, fourthRowY + oh2)
        spin.place(m + cw + m, fourthRowY, m + cw * 2 + m, fourthRowY + oh2)
        val fifthRowY = fourthRowY + oh2 + m * 0.6f
        clear.place(m, fifthRowY, m + cw, fifthRowY + oh2)
        aiBtn.place(m + cw + m, fifthRowY, m + cw * 2 + m, fifthRowY + oh2)

        val stripTop = h * 0.615f
        val cellW = (w - m * 2) / 19f
        val cellH = h * 0.032f
        for (n in 0..36) {
            val idx = if (n <= 18) n else n - 19
            val row = if (n <= 18) 0 else 1
            numRects.add(RectF(m + idx * cellW, stripTop + row * (cellH + m * 0.3f),
                m + (idx + 1) * cellW - 1f, stripTop + cellH + row * (cellH + m * 0.3f)))
        }
    }

    override fun update(dt: Float) {
        parts.update(dt)
        when (phase) {
            Phase.SPIN -> {
                spinT += dt
                val t = (spinT / spinDur).coerceIn(0f, 1f)
                wheelAngle = a0 + (wheelTarget - a0) * easeOutCubic(t)
                if (spinT >= spinDur) resolve()
            }
            Phase.RESULT -> {
                resultTimer -= dt
                if (resultTimer <= 0) newRound()
            }
            else -> {}
        }
    }

    private fun drawWheel(c: Canvas, cx: Float, cy: Float, R: Float) {
        val sq = 0.42f
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
        shadow.color = 0x77000000
        c.drawOval(RectF(cx - R * 1.05f, cy - R * 0.30f, cx + R * 1.05f, cy + R * 0.42f), shadow)

        c.save()
        c.translate(cx, cy)
        c.scale(1f, sq)

        val rim = Paint(Paint.ANTI_ALIAS_FLAG)
        rim.shader = RadialGradient(0f, 0f, R, intArrayOf(UI.GOLD_DARK, 0xFF5C4712.toInt(), UI.GOLD_DARK),
            null, Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, R, rim)

        val seg = 360f / 37f
        val pocket = Paint(Paint.ANTI_ALIAS_FLAG)
        pocket.style = Paint.Style.STROKE
        pocket.strokeWidth = R * 0.20f
        for (i in Roulette.ORDER.indices) {
            pocket.color = Roulette.colorOf(Roulette.ORDER[i])
            c.drawArc(-R * 0.88f, -R * 0.88f, R * 0.88f, R * 0.88f,
                wheelAngle + i * seg, seg + 0.8f, true, pocket)
        }

        val hub = Paint(Paint.ANTI_ALIAS_FLAG)
        hub.shader = RadialGradient(0f, -R * 0.15f, R * 0.62f,
            intArrayOf(0xFF3D3212.toInt(), 0xFF77601C.toInt(), 0xFF2A2110.toInt()), null, Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, R * 0.68f, hub)
        val spokes = Paint(Paint.ANTI_ALIAS_FLAG)
        spokes.color = 0xFFC9A94E.toInt()
        spokes.style = Paint.Style.STROKE
        spokes.strokeWidth = R * 0.03f
        for (k in 0 until 8) {
            val a = Math.toRadians((wheelAngle * 0.5f + k * 45f).toDouble())
            c.drawLine(0f, 0f, (Math.cos(a) * R * 0.66).toFloat(), (Math.sin(a) * R * 0.66).toFloat(), spokes)
        }
        val center = Paint(Paint.ANTI_ALIAS_FLAG)
        center.color = UI.GOLD
        c.drawCircle(0f, 0f, R * 0.10f, center)

        val numP = UI.text(R * 0.115f, UI.WHITE)
        numP.isFakeBoldText = true
        for (i in Roulette.ORDER.indices) {
            val a = Math.toRadians((wheelAngle + i * seg + seg / 2).toDouble())
            val nx = (Math.cos(a) * R * 0.88).toFloat()
            val ny = (Math.sin(a) * R * 0.88).toFloat()
            UI.drawTextCentered(c, Roulette.ORDER[i].toString(), nx, ny, numP)
        }
        c.restore()

        if (phase != Phase.BET) {
            val ba = Math.toRadians(ballAngle().toDouble())
            val br = R * 0.70f
            val bx = cx + (Math.cos(ba) * br).toFloat()
            val by = cy + (Math.sin(ba) * br * sq).toFloat()
            val ballShadow = Paint(Paint.ANTI_ALIAS_FLAG)
            ballShadow.color = 0x88000000.toInt()
            c.drawOval(RectF(bx - R * 0.055f, by + R * 0.02f, bx + R * 0.055f, by + R * 0.075f), ballShadow)
            val ball = Paint(Paint.ANTI_ALIAS_FLAG)
            ball.shader = RadialGradient(bx, by, R * 0.048f,
                intArrayOf(0xFFFFFFFF.toInt(), 0xFFC9C9C9.toInt(), 0xFF6E6E6E.toInt()), null, Shader.TileMode.CLAMP)
            c.drawCircle(bx, by, R * 0.048f, ball)
        }

        if (phase == Phase.RESULT) {
            val hi = Paint(Paint.ANTI_ALIAS_FLAG)
            hi.style = Paint.Style.STROKE
            hi.strokeWidth = R * 0.05f
            hi.color = UI.ACCENT
            c.save()
            c.translate(cx, cy)
            c.scale(1f, sq)
            c.drawCircle(0f, 0f, R * 0.80f, hi)
            c.restore()
        }
    }

    override fun drawGame(c: Canvas) {
        UI.fillBg(c, w, h)

        val title = UI.text(w * 0.055f, UI.GOLD_BRIGHT)
        UI.drawTextCentered(c, "РУЛЕТКА", w / 2f, h * 0.05f, title)

        val balP = UI.text(w * 0.035f, UI.GOLD_BRIGHT)
        c.drawText("БАНК: " + Bank.balance(context), w * 0.04f, UI.dp(context, 26f), balP)
        val sum = totalBet + pending
        if (sum > 0) c.drawText("СТАВКА: " + sum, w * 0.04f, UI.dp(context, 48f), balP)

        drawWheel(c, w / 2f, h * 0.30f, w * 0.34f)

        val stripTop = h * 0.615f
        val m = w * 0.04f
        val cellH = h * 0.032f
        val cellW = (w - m * 2) / 19f
        val numP = UI.text(cellH * 0.62f, UI.WHITE)
        for (n in 0..36) {
            val r = numRects[n]
            val body = Paint(Paint.ANTI_ALIAS_FLAG)
            body.color = Roulette.colorOf(n)
            c.drawRect(r, body)
            if (numSel == n && pending > 0) {
                val sel = Paint(Paint.ANTI_ALIAS_FLAG)
                sel.style = Paint.Style.STROKE
                sel.strokeWidth = UI.dp(context, 2f)
                sel.color = UI.GOLD_BRIGHT
                c.drawRect(r, sel)
            }
            UI.drawTextCentered(c, n.toString(), r.centerX(), r.centerY(), numP)
        }
        val hint = UI.text(w * 0.030f, UI.DIM)
        UI.drawTextCentered(c, "Нажми число — прямая ставка 35:1 (синее поле сверху)", w / 2f, stripTop - h * 0.022f, hint)

        for (i in outBets.indices) {
            val r = outRects[i]
            val body = Paint(Paint.ANTI_ALIAS_FLAG)
            body.color = when (outBets[i].type) {
                "red" -> UI.RED
                "black" -> UI.DARK
                "even", "odd", "low", "high", "d1", "d2", "d3" -> 0xFF23283A.toInt()
                else -> UI.DARK
            }
            c.drawRoundRect(r, r.height() / 2.4f, r.height() / 2.4f, body)
            val border = Paint(Paint.ANTI_ALIAS_FLAG)
            border.style = Paint.Style.STROKE
            border.strokeWidth = UI.dp(context, 1f)
            border.color = UI.GOLD_DARK
            c.drawRoundRect(r, r.height() / 2.4f, r.height() / 2.4f, border)
            if (selType == outBets[i].type && numSel < 0 && phase == Phase.BET) {
                val sel = Paint(Paint.ANTI_ALIAS_FLAG)
                sel.style = Paint.Style.STROKE
                sel.strokeWidth = UI.dp(context, 2.5f)
                sel.color = UI.GOLD_BRIGHT
                c.drawRoundRect(r, r.height() / 2.4f, r.height() / 2.4f, sel)
            }
            UI.drawTextCentered(c, outBets[i].label, r.centerX(), r.centerY(), UI.text(r.height() * 0.42f, UI.WHITE))
        }

        UI.drawTextCentered(c, message, w / 2f, h * 0.585f, UI.text(w * 0.042f, if (lastWin > 0) UI.ACCENT else UI.WHITE))

        UI.drawTextCentered(c, if (aiOn) "ИИ: СТАВИТ АВТОМАТОМ" else "ИИ: ВЫКЛ",
            aiBtn.rect.centerX(), aiBtn.rect.centerY(),
            UI.text(aiBtn.rect.height() * 0.40f, if (aiOn) UI.ACCENT else UI.DIM))

        for (b in btns) b.draw(c)
        parts.draw(c)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN) {
            if (phase == Phase.BET) {
                for (n in 0..36) {
                    if (numRects[n].contains(e.x, e.y)) {
                        numSel = n
                        return true
                    }
                }
                for (i in outBets.indices) {
                    if (outRects[i].contains(e.x, e.y)) {
                        numSel = -1
                        selType = outBets[i].type
                        return true
                    }
                }
            }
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
