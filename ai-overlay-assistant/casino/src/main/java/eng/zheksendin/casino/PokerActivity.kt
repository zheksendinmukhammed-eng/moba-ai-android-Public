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

class PokerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(PokerView(this))
        window.decorView.setBackgroundColor(UI.BG_BOTTOM)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

private class PokerView(ctx: Context) : GameView(ctx) {

    private enum class Phase { BET, HOLD, SHOW }

    private var phase = Phase.BET
    private var w = 0f
    private var h = 0f
    private val ante = 20L
    private var aiOn = false
    private var message = "СТАВКА 20 — ЖМИ РАЗДАТЬ"
    private val deck = Deck(1)
    private val player = ArrayList<Card>()
    private val holds = BooleanArray(5)
    private val cardRects = ArrayList<RectF>()

    private class Bot(val name: String) {
        val hand = ArrayList<Card>()
    }

    private val bots = listOf(Bot("Ринат"), Bot("Гоша"), Bot("Вегас"))
    private var winnerName = ""
    private var winnerHand = ""
    private val parts = Particles()

    private val btns = ArrayList<Btn>()
    private val deal = Btn("РАЗДАТЬ") { startDeal() }
    private val draw = Btn("ЗАМЕНИТЬ") { doDraw() }
    private val aiBtn = Btn("") { aiOn = !aiOn }
    private val again = Btn("ЕЩЁ РАЗ") { newRound() }

    init {
        btns.addAll(listOf(deal, draw, aiBtn, again))
    }

    private fun newRound() {
        phase = Phase.BET
        player.clear()
        holds.fill(false)
        for (b in bots) b.hand.clear()
        message = "СТАВКА 20 — ЖМИ РАЗДАТЬ"
        if (Bank.balance(context) < ante) {
            Bank.add(context, 1000)
            message = "БОНУС +1000 — СТАВКА 20"
        }
    }

    private fun startDeal() {
        if (Bank.balance(context) < ante) {
            Bank.add(context, 1000)
            message = "БОНУС +1000"
        }
        Bank.add(context, -ante)
        player.clear()
        holds.fill(false)
        for (b in bots) b.hand.clear()
        for (i in 0 until 5) player.add(deck.draw())
        for (b in bots) for (i in 0 until 5) b.hand.add(deck.draw())
        phase = Phase.HOLD
        message = if (aiOn) "ИИ ВЫБИРАЕТ ЧТО ОСТАВИТЬ" else "ЖМИ НА КАРТЫ ЧТО ОСТАВИТЬ"
        if (aiOn) {
            aiChooseHolds()
        }
    }

    private fun aiChooseHolds() {
        holds.fill(false)
        val cnt = HashMap<Int, Int>()
        for (cd in player) cnt[cd.rank] = (cnt[cd.rank] ?: 0) + 1
        val suits = player.map { it.suit }.toSet().size
        val rs = player.map { it.rank }.distinct().sorted()
        val straight4 = rs.size == 5 && (rs[4] - rs[0] == 4 || (rs[4] - rs[0] == 4))
        for (i in player.indices) {
            val cd = player[i]
            val same = cnt[cd.rank] ?: 0
            if (same >= 2) holds[i] = true
            else if (suits == 4) holds[i] = true
            else if (cnt.values.any { it == 4 }) holds[i] = true
            else if (same == 1 && cd.rank >= 11 && suits >= 4) holds[i] = true
            else if (straight4) holds[i] = true
            else if (cd.rank >= 11 && Random.nextInt(100) < 40) holds[i] = true
        }
    }

    private fun botDraw(b: Bot) {
        val cnt = HashMap<Int, Int>()
        for (cd in b.hand) cnt[cd.rank] = (cnt[cd.rank] ?: 0) + 1
        for (i in b.hand.indices) {
            val same = cnt[b.hand[i].rank] ?: 0
            val keep = same >= 2 || Random.nextInt(100) < 15
            if (!keep) b.hand[i] = deck.draw()
        }
    }

    private fun doDraw() {
        for (i in player.indices) {
            if (!holds[i]) player[i] = deck.draw()
        }
        for (b in bots) botDraw(b)
        phase = Phase.SHOW
        val ps = PokerEval.score(player)
        var best = ps
        var bestName = "ТЫ"
        var bestHand = PokerEval.name(player)
        for (b in bots) {
            val s = PokerEval.score(b.hand)
            if (s > best) {
                best = s
                bestName = b.name
                bestHand = PokerEval.name(b.hand)
            }
        }
        winnerName = bestName
        winnerHand = bestHand
        if (bestName == "ТЫ") {
            Bank.add(context, ante * 4)
            message = "ПОБЕДА! " + winnerHand + " → +" + ante * 4
            parts.burst(w / 2f, h * 0.4f, UI.GOLD, 50)
        } else {
            message = winnerName + " выиграл с " + winnerHand
        }
    }

    override fun onSizeChanged(vw: Int, vh: Int, ow: Int, oh: Int) {
        super.onSizeChanged(vw, vh, ow, oh)
        w = vw.toFloat()
        h = vh.toFloat()
        layoutCards()
        val m = w * 0.05f
        val bw = (w - m * 2 - m) / 2f
        val bh = h * 0.075f
        val y1 = h - bh * 2.3f
        val y2 = h - bh * 1.1f
        val aiW = w * 0.42f
        aiBtn.place(w - m - aiW, UI.dp(context, 8f), w - m, UI.dp(context, 8f) + bh * 0.75f)
        deal.place(w * 0.25f, h * 0.60f, w * 0.75f, h * 0.60f + bh * 1.15f)
        draw.place(m, y1, m + bw, y1 + bh)
        again.place(m + bw + m, y1, m + bw * 2 + m, y1 + bh)
    }

    private fun layoutCards() {
        cardRects.clear()
        val cw = w * 0.16f
        val ch = cw * 1.45f
        val gap = w * 0.025f
        val startX = (w - cw * 5 - gap * 4) / 2f
        for (i in 0 until 5) {
            cardRects.add(RectF(startX + i * (cw + gap), h * 0.42f, startX + i * (cw + gap) + cw, h * 0.42f + ch))
        }
    }

    override fun update(dt: Float) {
        parts.update(dt)
        deal.visible = phase == Phase.BET
        draw.visible = phase == Phase.HOLD
        again.visible = phase == Phase.SHOW
    }

    override fun drawGame(c: Canvas) {
        UI.fillBg(c, w, h)
        val felt = Paint()
        felt.shader = LinearGradient(0f, h * 0.08f, 0f, h, UI.FELT, UI.FELT_DARK, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(w * 0.02f, h * 0.06f, w * 0.98f, h * 0.80f), w * 0.06f, w * 0.06f, felt)
        val feltBorder = Paint(Paint.ANTI_ALIAS_FLAG)
        feltBorder.style = Paint.Style.STROKE
        feltBorder.strokeWidth = UI.dp(context, 2f)
        feltBorder.color = 0xFF8A6A1F.toInt()
        c.drawRoundRect(RectF(w * 0.02f, h * 0.06f, w * 0.98f, h * 0.80f), w * 0.06f, w * 0.06f, feltBorder)

        val balP = UI.text(w * 0.035f, UI.GOLD_BRIGHT)
        c.drawText("БАНК: " + Bank.balance(context), w * 0.04f, UI.dp(context, 24f), balP)
        UI.drawTextCentered(c, if (aiOn) "ИИ: ВКЛ" else "ИИ: ВЫКЛ", aiBtn.rect.centerX(), aiBtn.rect.centerY(),
            UI.text(aiBtn.rect.height() * 0.42f, if (aiOn) UI.ACCENT else UI.DIM))

        val cw = w * 0.16f
        val ch = cw * 1.45f
        layoutCards()

        for (bi in bots.indices) {
            val bx = w * (0.22f + bi * 0.28f)
            val by = h * 0.10f
            val small = cw * 0.45f
            val sch = small * 1.45f
            val nameP = UI.text(w * 0.032f, UI.WHITE)
            UI.drawTextCentered(c, bots[bi].name, bx, by - h * 0.015f, nameP)
            for (i in 0 until 5) {
                val faceUp = phase == Phase.SHOW
                UI.drawCard(c, bx - (5 * (small * 0.62f) - small * 0.38f) / 2f + i * small * 0.62f, by, small, sch,
                    bots[bi].hand.getOrNull(i), !faceUp)
            }
            if (phase == Phase.SHOW) {
                val hp = UI.text(w * 0.026f, UI.DIM)
                UI.drawTextCentered(c, PokerEval.name(bots[bi].hand), bx, by + sch + h * 0.018f, hp)
            }
        }

        UI.drawTextCentered(c, "ТВОИ КАРТЫ", w / 2f, h * 0.395f, UI.text(w * 0.032f, UI.WHITE))
        for (i in 0 until 5) {
            val r = cardRects[i]
            UI.drawCard(c, r.left, r.top, cw, ch, player.getOrNull(i), false)
            if (phase == Phase.HOLD && holds[i]) {
                val sel = Paint(Paint.ANTI_ALIAS_FLAG)
                sel.style = Paint.Style.STROKE
                sel.strokeWidth = UI.dp(context, 3f)
                sel.color = UI.GOLD_BRIGHT
                c.drawRoundRect(r, cw * 0.12f, cw * 0.12f, sel)
                val tag = UI.text(w * 0.026f, UI.GOLD_BRIGHT)
                UI.drawTextCentered(c, "ОСТАВИТЬ", r.centerX(), r.top - h * 0.015f, tag)
            }
        }
        if (phase == Phase.SHOW) {
            val hp = UI.text(w * 0.03f, UI.ACCENT)
            UI.drawTextCentered(c, PokerEval.name(player), w / 2f, h * 0.42f + ch + h * 0.03f, hp)
        }

        UI.drawTextCentered(c, message, w / 2f, h * 0.70f, UI.text(w * 0.038f, UI.WHITE))

        for (b in btns) b.draw(c)
        parts.draw(c)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN) {
            if (phase == Phase.HOLD && !aiOn) {
                for (i in cardRects.indices) {
                    if (cardRects[i].contains(e.x, e.y)) {
                        holds[i] = !holds[i]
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
