package eng.zheksendin.casino

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

class LobbyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val v = LobbyView(this)
        setContentView(v)
        window.decorView.setBackgroundColor(UI.BG_BOTTOM)
    }
}

private class LobbyView(ctx: Context) : GameView(ctx) {

    class Item(val icon: String, val title: String, val sub: String, val target: Class<*>)

    private val items = listOf(
        Item("♠", "БЛЭКДЖЕК", "ИИ играет за тебя по оптимальной стратегии", BlackjackActivity::class.java),
        Item("♦", "ПОКЕР", "Пять карт против трёх ботов с ИИ", PokerActivity::class.java),
        Item("◉", "РУЛЕТКА 3D", "Настоящее колесо с перспективой", RouletteActivity::class.java),
        Item("7", "СЛОТЫ 777", "Три барабана, крупная игра", SlotsActivity::class.java),
        Item("▲", "КРЭШ", "Забери до взрыва. ИИ выведет сам", CrashActivity::class.java),
        Item("₸", "БАНК KASSA", "Забери выигрыш в золотую карту", BankActivity::class.java)
    )

    private val rects = ArrayList<RectF>()
    private val parts = Particles()
    private var shine = 0f
    private var w = 0f
    private var h = 0f
    private var balance = Bank.balance(ctx)

    override fun onSizeChanged(vw: Int, vh: Int, ow: Int, oh: Int) {
        super.onSizeChanged(vw, vh, ow, oh)
        w = vw.toFloat()
        h = vh.toFloat()
        rects.clear()
        val top = h * 0.30f
        val cardH = (h - top - UI.dp(context, 20f)) / items.size
        for (i in items.indices) {
            rects.add(RectF(w * 0.06f, top + i * cardH + cardH * 0.08f, w * 0.94f, top + (i + 1) * cardH - cardH * 0.08f))
        }
    }

    override fun update(dt: Float) {
        shine += dt * 0.25f
        if (shine > 1.4f) shine = -0.2f
        parts.update(dt)
    }

    override fun drawGame(c: Canvas) {
        UI.fillBg(c, w, h)

        val title = UI.goldText(w * 0.115f)
        UI.drawTextCentered(c, "CASINO AI", w / 2f, h * 0.10f, title)
        val sub = UI.text(w * 0.045f, UI.DIM)
        UI.drawTextCentered(c, "ИИ играет за тебя", w / 2f, h * 0.155f, sub)

        val shineP = Paint(Paint.ANTI_ALIAS_FLAG)
        val sx = w * shine
        shineP.shader = LinearGradient(sx - w * 0.15f, 0f, sx + w * 0.15f, h * 0.2f,
            0x00000000.toInt(), 0x33FFFFFF.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h * 0.2f, shineP)

        balance = Bank.balance(context)
        val chipR = UI.dp(context, 17f)
        UI.drawChip(c, w * 0.5f - chipR * 3.6f, h * 0.225f, chipR, balance)
        val bal = UI.text(w * 0.05f, UI.GOLD_BRIGHT)
        UI.drawTextCentered(c, balance.toString(), w * 0.5f + chipR, h * 0.225f, bal)

        for (i in items.indices) {
            val r = rects[i]
            val body = Paint(Paint.ANTI_ALIAS_FLAG)
            body.shader = LinearGradient(r.left, r.top, r.right, r.bottom,
                0xFF1C2438.toInt(), 0xFF10141F.toInt(), Shader.TileMode.CLAMP)
            c.drawRoundRect(r, r.height() * 0.24f, r.height() * 0.24f, body)
            val border = Paint(Paint.ANTI_ALIAS_FLAG)
            border.style = Paint.Style.STROKE
            border.strokeWidth = UI.dp(context, 1.5f)
            border.color = 0xFF8A6A1F.toInt()
            c.drawRoundRect(r, r.height() * 0.24f, r.height() * 0.24f, border)

            val icon = UI.text(r.height() * 0.5f, UI.GOLD)
            UI.drawTextCentered(c, items[i].icon, r.left + r.height() * 0.55f, r.centerY(), icon)
            val t1 = UI.text(r.height() * 0.26f, UI.WHITE, Paint.Align.LEFT)
            c.drawText(items[i].title, r.left + r.height() * 1.05f, r.top + r.height() * 0.42f, t1)
            val t2 = UI.text(r.height() * 0.155f, UI.DIM, Paint.Align.LEFT)
            c.drawText(items[i].sub, r.left + r.height() * 1.05f, r.top + r.height() * 0.68f, t2)
        }
        parts.draw(c)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN) {
            for (i in rects.indices) {
                if (rects[i].contains(e.x, e.y)) {
                    parts.burst(e.x, e.y, UI.GOLD, 14)
                    context.startActivity(Intent(context, items[i].target))
                    return true
                }
            }
        }
        return true
    }
}
