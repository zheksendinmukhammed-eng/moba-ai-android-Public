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

class BlackjackActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(BJView(this))
        window.decorView.setBackgroundColor(UI.BG_BOTTOM)
    }
}

private class BJView(ctx: Context) : GameView(ctx) {

    private enum class Phase { BET, PLAY, DEALER, RESULT }

    private var phase = Phase.BET
    private var w = 0f
    private var h = 0f
    private var balance = Bank.balance(ctx)
    private var bet = 0L
    private var lastBet = 50L
    private var aiOn = false
    private var message = ""
    private var messageColor = UI.WHITE
    private var resultWin = 0L

    private val deck = Deck(6)
    private val player = ArrayList<Card>()
    private val dealer = ArrayList<Card>()
    private var aiTimer = 0f
    private var dealerTimer = 0f
    private var aiActed = false
    private val parts = Particles()

    private val btns = ArrayList<Btn>()
    private val chip10 = Btn("+10") { addBet(10) }
    private val chip50 = Btn("+50") { addBet(50) }
    private val chip100 = Btn("+100") { addBet(100) }
    private val chip500 = Btn("+500") { addBet(500) }
    private val clear = Btn("СБРОС") { bet = 0 }
    private val deal = Btn("РАЗДАТЬ") { startDeal() }
    private val hit = Btn("ЕЩЁ") { playerHit() }
    private val stand = Btn("ХВАТИТ") { toDealer() }
    private val dbl = Btn("×2") { playerDouble() }
    private val again = Btn("ЕЩЁ РАЗ") { newRound() }
    private val aiBtn = Btn("") { toggleAi() }
    private val maxBtn = Btn("МАКС") { addBet(balance) }

    init {
        btns.addAll(listOf(chip10, chip50, chip100, chip500, maxBtn, clear, deal, hit, stand, dbl, again, aiBtn))
    }

    private fun toggleAi() {
        aiOn = !aiOn
    }

    private fun addBet(v: Long) {
        val real = v.coerceAtMost(balance)
        bet += real
    }

    private fun newRound() {
        phase = Phase.BET
        player.clear()
        dealer.clear()
        message = ""
        if (balance <= 0) {
            Bank.add(ctx2(), 1000)
            message = "БОНУС +1000"
            messageColor = UI.ACCENT
        }
    }

    private fun ctx2(): Context = context

    private fun startDeal() {
        if (bet <= 0) return
        if (bet > balance) bet = balance
        balance = Bank.add(context, -bet)
        lastBet = bet
        player.clear()
        dealer.clear()
        player.add(deck.draw())
        dealer.add(deck.draw())
        player.add(deck.draw())
        dealer.add(deck.draw())
        phase = Phase.PLAY
        aiTimer = 0.8f
        aiActed = false
        message = ""
    }

    private fun handValue(h: List<Card>): Int {
        var t = 0
        var aces = 0
        for (cd in h) {
            t += cd.blackjackValue()
            if (cd.rank == 14) aces++
        }
        while (t > 21 && aces > 0) {
            t -= 10
            aces--
        }
        return t
    }

    private fun isSoft(h: List<Card>): Boolean {
        var t = 0
        var aces = 0
        for (cd in h) {
            t += cd.blackjackValue()
            if (cd.rank == 14) aces++
        }
        return aces > 0 && t + 10 <= 21
    }

    private fun aiAction(): String {
        val up = dealer[0].blackjackValue()
        val v = handValue(player)
        val soft = isSoft(player)
        if (soft) {
            return when {
                v >= 19 -> "stand"
                v == 18 -> when {
                    up in 3..6 -> "double"
                    up == 2 || up == 7 || up == 8 -> "stand"
                    else -> "hit"
                }
                v >= 15 && up in 4..6 -> "double"
                else -> "hit"
            }
        }
        return when {
            v >= 17 -> "stand"
            v in 13..16 -> if (up in 2..6) "stand" else "hit"
            v == 12 -> if (up in 4..6) "stand" else "hit"
            v == 11 -> "double"
            v == 10 -> if (up in 2..9) "double" else "hit"
            v == 9 -> if (up in 3..6) "double" else "hit"
            else -> "hit"
        }
    }

    private fun playerHit() {
        player.add(deck.draw())
        if (handValue(player) > 21) {
            finishRound("ПЕРЕБОР — ПРОИГРЫШ", UI.DANGER)
        }
    }

    private fun playerDouble() {
        val extra = bet.coerceAtMost(balance)
        balance = Bank.add(context, -extra)
        bet += extra
        player.add(deck.draw())
        if (handValue(player) > 21) {
            finishRound("ПЕРЕБОР — ПРОИГРЫШ", UI.DANGER)
        } else {
            toDealer()
        }
    }

    private fun toDealer() {
        phase = Phase.DEALER
        dealerTimer = 0.7f
    }

    private fun dealerTurn() {
        while (handValue(dealer) < 17) dealer.add(deck.draw())
        val pv = handValue(player)
        val dv = handValue(dealer)
        val pBJ = player.size == 2 && pv == 21
        val dBJ = dealer.size == 2 && dv == 21
        val win: Long
        val msg: String
        val col: Int
        when {
            pv > 21 -> { win = 0; msg = "ПЕРЕБОР"; col = UI.DANGER }
            dBJ && !pBJ -> { win = 0; msg = "БЛЭКДЖЕК У ДИЛЕРА"; col = UI.DANGER }
            pBJ && !dBJ -> { win = bet + bet * 3 / 2 + bet; msg = "БЛЭКДЖЕК! 3:2"; col = UI.ACCENT }
            dv > 21 -> { win = bet * 2; msg = "У ДИЛЕРА ПЕРЕБОР"; col = UI.ACCENT }
            pv > dv -> { win = bet * 2; msg = "ТЫ ВЫИГРАЛ"; col = UI.ACCENT }
            pv == dv -> { win = bet; msg = "НИЧЬЯ — СТАВКА ВОЗВРАЩЕНА"; col = UI.WHITE }
            else -> { win = 0; msg = "ДИЛЕР СИЛЬНЕЕ"; col = UI.DANGER }
        }
        resultWin = win
        balance = Bank.add(context, win)
        phase = Phase.RESULT
        message = msg
        messageColor = col
        if (win > bet && resultWin > 0) parts.burst(w / 2f, h * 0.35f, UI.GOLD, 40)
    }

    private fun finishRound(msg: String, col: Int) {
        resultWin = 0
        phase = Phase.RESULT
        message = msg
        messageColor = col
    }

    override fun onSizeChanged(vw: Int, vh: Int, ow: Int, oh: Int) {
        super.onSizeChanged(vw, vh, ow, oh)
        w = vw.toFloat()
        h = vh.toFloat()
        layout()
    }

    private fun layout() {
        val m = w * 0.05f
        val bw = (w - m * 2 - m) / 2f
        val bh = h * 0.075f
        val y1 = h - bh * 2.4f
        val y2 = h - bh * 1.1f
        val aiW = w * 0.42f
        aiBtn.place(w - m - aiW, UI.dp(context, 8f), w - m, UI.dp(context, 8f) + bh * 0.75f)
        if (phase == Phase.BET) {
            val cw = (w - m * 2 - m * 2) / 3f
            chip10.place(m, y2, m + cw, y2 + bh)
            chip50.place(m + cw + m, y2, m + cw * 2 + m, y2 + bh)
            chip100.place(m + (cw + m) * 2, y2, m + cw * 3 + m * 2, y2 + bh)
            maxBtn.place(m, y1, m + cw, y1 + bh)
            chip500.place(m + cw + m, y1, m + cw * 2 + m, y1 + bh)
            clear.place(m + (cw + m) * 2, y1, m + cw * 3 + m * 2, y1 + bh)
            deal.place(w * 0.22f, y1 - bh * 1.5f, w * 0.78f, y1 - bh * 1.5f + bh * 1.15f)
            hit.visible = false; stand.visible = false; dbl.visible = false; again.visible = false
        } else if (phase == Phase.PLAY) {
            deal.visible = false
            chip10.visible = false; chip50.visible = false; chip100.visible = false; chip500.visible = false
            maxBtn.visible = false; clear.visible = false; again.visible = false
            val canDouble = player.size == 2 && balance >= bet
            dbl.visible = canDouble
            if (canDouble) {
                hit.place(m, y1, m + bw, y1 + bh)
                dbl.place(m + bw + m, y1, m + bw * 2 + m, y1 + bh)
                stand.place(m, y2, m + bw, y2 + bh)
                aiBtn.place(m + bw + m, y2, m + bw * 2 + m, y2 + bh)
            } else {
                hit.place(m, y1, m + bw, y1 + bh)
                stand.place(m + bw + m, y1, m + bw * 2 + m, y1 + bh)
                aiBtn.place(m, y2, m + bw, y2 + bh)
            }
        } else if (phase == Phase.RESULT) {
            deal.visible = false
            hit.visible = false; stand.visible = false; dbl.visible = false
            chip10.visible = false; chip50.visible = false; chip100.visible = false; chip500.visible = false
            maxBtn.visible = false; clear.visible = false
            again.place(w * 0.25f, y2, w * 0.75f, y2 + bh)
            aiBtn.place(w * 0.25f, y1, w * 0.75f, y1 + bh)
        }
        chip10.visible = phase == Phase.BET
        chip50.visible = phase == Phase.BET
        chip100.visible = phase == Phase.BET
        chip500.visible = phase == Phase.BET
        maxBtn.visible = phase == Phase.BET
        clear.visible = phase == Phase.BET
        deal.visible = phase == Phase.BET
        hit.visible = phase == Phase.PLAY
        stand.visible = phase == Phase.PLAY
        dbl.visible = phase == Phase.PLAY && player.size == 2 && balance >= bet
        again.visible = phase == Phase.RESULT
    }

    override fun update(dt: Float) {
        parts.update(dt)
        if (phase == Phase.PLAY && aiOn && !aiActed) {
            aiTimer -= dt
            if (aiTimer <= 0) {
                aiActed = true
                when (aiAction()) {
                    "hit" -> { playerHit(); aiTimer = 0.7f; aiActed = false }
                    "double" -> if (player.size == 2 && balance >= bet) { playerDouble() } else { playerHit(); aiTimer = 0.7f; aiActed = false }
                    else -> toDealer()
                }
            }
        }
        if (phase == Phase.DEALER) {
            dealerTimer -= dt
            if (dealerTimer <= 0) {
                if (handValue(dealer) < 17) {
                    dealer.add(deck.draw())
                    dealerTimer = 0.7f
                } else {
                    dealerTurn()
                }
            }
        }
        layout()
    }

    override fun drawGame(c: Canvas) {
        UI.fillBg(c, w, h)
        val felt = Paint()
        felt.shader = LinearGradient(0f, h * 0.08f, 0f, h, UI.FELT, UI.FELT_DARK, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(w * 0.02f, h * 0.06f, w * 0.98f, h * 0.72f), w * 0.06f, w * 0.06f, felt)
        val feltBorder = Paint(Paint.ANTI_ALIAS_FLAG)
        feltBorder.style = Paint.Style.STROKE
        feltBorder.strokeWidth = UI.dp(context, 2f)
        feltBorder.color = 0xFF8A6A1F.toInt()
        c.drawRoundRect(RectF(w * 0.02f, h * 0.06f, w * 0.98f, h * 0.72f), w * 0.06f, w * 0.06f, feltBorder)

        val balance = Bank.balance(context)
        val balP = UI.text(w * 0.035f, UI.GOLD_BRIGHT)
        c.drawText("БАНК: " + balance, w * 0.04f, UI.dp(context, 24f), balP)
        if (bet > 0) {
            c.drawText("СТАВКА: " + bet, w * 0.04f, UI.dp(context, 46f), balP)
        }
        UI.drawTextCentered(c, if (aiOn) "ИИ: ВКЛ" else "ИИ: ВЫКЛ", aiBtn.rect.centerX(), aiBtn.rect.centerY(), UI.text(aiBtn.rect.height() * 0.42f, if (aiOn) UI.ACCENT else UI.DIM))

        val cw = w * 0.145f
        val ch = cw * 1.45f

        val dLabel = UI.text(w * 0.035f, UI.WHITE)
        c.drawText("ДИЛЕР" + if (phase != Phase.BET && dealer.isNotEmpty()) " — " + handValue(dealer) else "", w * 0.5f - dLabel.measureText("ДИЛЕР") / 2f, h * 0.115f, dLabel)
        for (i in dealer.indices) {
            val cd = dealer[i]
            val hide = phase == Phase.PLAY && i == 1
            UI.drawCard(c, w / 2f - (dealer.size * (cw * 0.62f) - cw * 0.38f) / 2f + i * cw * 0.62f, h * 0.135f, cw, ch, cd, hide)
        }

        val pLabel = UI.text(w * 0.035f, UI.WHITE)
        val pv = handValue(player)
        c.drawText(if (player.isEmpty()) "СТАВЬ ФИШКИ И ЖМИ РАЗДАТЬ" else "ТЫ — " + pv, w * 0.5f - pLabel.measureText("СТАВЬ ФИШКИ И ЖМИ РАЗДАТЬ") / 2f, h * 0.445f, pLabel)
        for (i in player.indices) {
            val cd = player[i]
            UI.drawCard(c, w / 2f - (player.size * (cw * 0.62f) - cw * 0.38f) / 2f + i * cw * 0.62f, h * 0.475f, cw, ch, cd, false)
        }

        if (phase == Phase.BET && bet > 0) {
            UI.drawChip(c, w * 0.5f, h * 0.41f, cw * 0.42f, bet)
        }

        if (message.isNotEmpty()) {
            UI.drawTextCentered(c, message, w / 2f, h * 0.375f, UI.text(w * 0.065f, messageColor))
        }

        for (b in btns) b.draw(c)
        parts.draw(c)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN) {
            for (b in btns) {
                if (b.hit(e.x, e.y)) {
                    if (b === aiBtn) toggleAi() else b.action()
                    return true
                }
            }
        }
        return true
    }
}
