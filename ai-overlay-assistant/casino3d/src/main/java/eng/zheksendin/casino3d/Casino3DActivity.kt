package eng.zheksendin.casino3d

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class Casino3DActivity : com.badlogic.gdx.backends.android.AndroidApplication() {

    private lateinit var world: World
    private lateinit var bal: TextView
    private lateinit var msg: TextView
    private lateinit var walkPanel: LinearLayout
    private val gamePanels = HashMap<String, LinearLayout>()
    private lateinit var playBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        world = World()
        val cfg = com.badlogic.gdx.backends.android.AndroidApplicationConfiguration()
        cfg.r = 8; cfg.g = 8; cfg.b = 8; cfg.a = 8
        cfg.useAccelerometer = false
        cfg.useCompass = false
        cfg.useRotationVectorSensor = false
        initialize(world, cfg)

        val root = Overlay.root(this)
        root.setPadding(12, 6, 12, 10)

        val title = Overlay.title(this, "CASINO 3D")
        bal = Overlay.label(this, "", 15f, 0xFFE8C15A.toInt())
        msg = Overlay.label(this, "Ходи по залу: левая половина экрана — идти, правая — крутить камеру", 13f, 0xFF9AA3B5.toInt())

        walkPanel = Overlay.root(this)
        walkPanel.orientation = LinearLayout.HORIZONTAL
        playBtn = Overlay.button(this, "ИГРАТЬ") { }
        playBtn.visibility = android.view.View.GONE
        val playBtnHolder = LinearLayout(this)
        playBtnHolder.orientation = LinearLayout.HORIZONTAL
        playBtnHolder.gravity = android.view.Gravity.CENTER
        playBtnHolder.addView(playBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(8, 2, 8, 2)
        })
        walkPanel.addView(playBtnHolder)

        root.addView(title)
        root.addView(bal)
        root.addView(msg)
        root.addView(walkPanel)

        buildRoulettePanel(root)
        buildBlackjackPanel(root)
        buildPokerPanel(root)
        buildSlotsPanel(root)
        buildCrashPanel(root)
        buildBaccaratPanel(root)
        buildVideoPokerPanel(root)

        Overlay.show(this, root)

        world.onNear = { name, play ->
            runOnUiThread {
                if (name != null && world.walkState()) {
                    playBtn.text = "ИГРАТЬ — " + name
                    playBtn.visibility = android.view.View.VISIBLE
                    playBtn.setOnClickListener { enterGame(play ?: "roulette") }
                } else {
                    playBtn.visibility = android.view.View.GONE
                }
            }
        }

        world.onMsg = { text, color ->
            runOnUiThread {
                msg.text = text
                msg.setTextColor(color)
            }
        }

        world.onState = { runOnUiThread { refreshPanels(); refreshBalance() } }
        world.onUi = { runOnUiThread { refreshBalance() } }

        refreshPanels()
        refreshBalance()
    }

    private fun refreshBalance() {
        bal.text = "БАНК: " + Bank3D.balance(this)
    }

    private fun enterGame(play: String) {
        world.enterStation(play)
    }

    private fun backToHall() {
        world.exitStation()
    }

    private fun refreshPanels() {
        walkPanel.visibility = if (world.walkState()) android.view.View.VISIBLE else android.view.View.GONE
        val cur = world.currentPlay()
        for ((play, panel) in gamePanels) {
            panel.visibility = if (cur == play) android.view.View.VISIBLE else android.view.View.GONE
        }
        if (cur != null) {
            msg.text = when (cur) {
                "blackjack" -> world.bjMsg
                "poker" -> world.pkMsg
                "slots" -> world.slotsMsg
                "crash" -> world.crashMsg
                "baccarat" -> world.bcMsg
                "videopoker" -> world.vpMsg
                else -> "ДЕЛАЙ СТАВКИ"
            }
            msg.setTextColor(0xFFFFFFFF.toInt())
        } else if (world.walkState()) {
            msg.text = "Ходи по залу: левая половина экрана — идти, правая — крутить камеру"
            msg.setTextColor(0xFF9AA3B5.toInt())
        }
        refreshBalance()
    }

    private fun exitBtn(): Button = Overlay.button(this, "В ЗАЛ") { backToHall() }

    private fun chipBtn(t: String, v: Long, fn: (Long) -> Unit): Button {
        return Overlay.button(this, t) {
            fn(v)
            refreshBalance()
        }
    }

    private fun buildRoulettePanel(root: LinearLayout) {
        var pending = 0L
        var selType = "red"
        var numSel = -1
        var aiOn = false

        val panel = Overlay.root(this)
        val info = Overlay.label(this, "СТАВКА: 0   (КРАС)", 13f, 0xFF9AA3B5.toInt())

        fun refreshInfo() {
            info.text = "СТАВКА: $pending   ТИП: " + (if (numSel >= 0) "ЧИСЛО $numSel (x35)" else selType) + (if (aiOn) "   ИИ ВКЛ" else "")
        }

        val typeButtons = ArrayList<Pair<Button, String>>()
        fun typeBtn(t: String, type: String): Button {
            val b = Overlay.button(this, t) {
                selType = type
                numSel = -1
                for (pair in typeButtons) {
                    pair.first.setBackgroundColor(if (pair.second == type) 0xFF3D3212.toInt() else 0xFF1B1E27.toInt())
                }
                refreshInfo()
            }
            typeButtons.add(Pair(b, type))
            return b
        }

        var aiBtn: Button? = null
        fun toggleAi() {
            aiOn = !aiOn
            aiBtn?.text = if (aiOn) "ИИ: СТАВИТ САМ" else "ИИ: ВЫКЛ"
            refreshInfo()
        }
        aiBtn = Overlay.button(this, "ИИ: ВЫКЛ") { toggleAi() }

        panel.addView(Overlay.row(this,
            chipBtn("+10", 10) { pending += it },
            chipBtn("+50", 50) { pending += it },
            chipBtn("+100", 100) { pending += it },
            chipBtn("+500", 500) { pending += it }
        ))
        panel.addView(info)
        panel.addView(Overlay.row(this, typeBtn("КРАС", "red"), typeBtn("ЧЁРН", "black"), typeBtn("ЧЁТ", "even")))
        panel.addView(Overlay.row(this, typeBtn("НЕЧ", "odd"), typeBtn("1-18", "low"), typeBtn("19-36", "high")))
        panel.addView(Overlay.row(this, typeBtn("1-12", "d1"), typeBtn("13-24", "d2"), typeBtn("25-36", "d3")))
        panel.addView(Overlay.row(this, aiBtn!!, Overlay.button(this, "КРУТИТЬ") {
            var total = pending
            if (total <= 0 && aiOn) total = 50
            if (world.spinRoulette(total, numSel, selType, aiOn)) {
                pending = 0
                refreshInfo()
                msg.text = "ШАРИК КРУТИТСЯ..."
            }
        }, exitBtn()))

        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["roulette"] = panel
    }

    private fun buildBlackjackPanel(root: LinearLayout) {
        var bet = 50L
        var aiOn = false

        val panel = Overlay.root(this)
        val info = Overlay.label(this, "", 13f, 0xFF9AA3B5.toInt())

        fun refreshInfo() {
            info.text = "СТАВКА: $bet" + (if (aiOn) "   ИИ ИГРАЕТ" else "")
        }
        refreshInfo()

        var aiBtn: Button? = null
        fun toggleBjAi() {
            aiOn = !aiOn
            world.bjSetAi(aiOn)
            aiBtn?.text = if (aiOn) "ИИ: ИГРАЕТ ЗА ТЕБЯ" else "ИИ: ВЫКЛ"
            refreshInfo()
        }
        aiBtn = Overlay.button(this, "ИИ: ВЫКЛ") { toggleBjAi() }

        panel.addView(Overlay.row(this,
            chipBtn("10", 10) { bet = it; world.bjSetBet(it) },
            chipBtn("50", 50) { bet = it; world.bjSetBet(it) },
            chipBtn("100", 100) { bet = it; world.bjSetBet(it) },
            chipBtn("500", 500) { bet = it; world.bjSetBet(it) }
        ))
        panel.addView(info)
        panel.addView(Overlay.row(this,
            Overlay.button(this, "РАЗДАТЬ") { world.bjDeal(); refreshPanels() },
            Overlay.button(this, "ЕЩЁ") { world.bjHit(); refreshPanels() },
            Overlay.button(this, "ХВАТИТ") { world.bjStand(); refreshPanels() },
            Overlay.button(this, "×2") { world.bjDbl(); refreshPanels() }
        ))
        panel.addView(Overlay.row(this, aiBtn!!,
            Overlay.button(this, "ЕЩЁ РАЗ") { world.bjNew(); refreshPanels() }, exitBtn()))

        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["blackjack"] = panel
    }

    private fun buildPokerPanel(root: LinearLayout) {
        val panel = Overlay.root(this)
        panel.addView(Overlay.label(this, "Анте 20, победитель забирает банк 80. ИИ сам решает что оставить.", 12f, 0xFF9AA3B5.toInt()))
        panel.addView(Overlay.row(this,
            Overlay.button(this, "РАЗДАТЬ") { world.pokerDeal(); refreshPanels() },
            Overlay.button(this, "ЗАМЕНИТЬ ПО ИИ") { world.pokerDraw(); refreshPanels() },
            Overlay.button(this, "ЕЩЁ РАЗ") { world.pokerNew(); refreshPanels() },
            exitBtn()
        ))
        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["poker"] = panel
    }

    private fun buildSlotsPanel(root: LinearLayout) {
        var aiOn = false
        val panel = Overlay.root(this)
        var aiBtn: Button? = null
        fun toggleSlotsAi() {
            aiOn = !aiOn
            world.slotsSetAuto(aiOn)
            aiBtn?.text = if (aiOn) "АВТО ИИ: ИГРАЕТ" else "АВТО ИИ: ВЫКЛ"
        }
        aiBtn = Overlay.button(this, "АВТО ИИ: ВЫКЛ") { toggleSlotsAi() }
        panel.addView(Overlay.row(this,
            chipBtn("10", 10) { world.slotsSetBet(it) },
            chipBtn("50", 50) { world.slotsSetBet(it) },
            chipBtn("100", 100) { world.slotsSetBet(it) },
            chipBtn("500", 500) { world.slotsSetBet(it) }
        ))
        panel.addView(Overlay.row(this,
            Overlay.button(this, "СПИН") { if (world.slotsSpin()) refreshPanels() },
            aiBtn!!, exitBtn()
        ))
        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["slots"] = panel
    }

    private fun buildCrashPanel(root: LinearLayout) {
        var aiOn = false
        val panel = Overlay.root(this)
        var aiBtn: Button? = null
        fun toggleCrashAi() {
            aiOn = !aiOn
            world.crashSetAi(aiOn)
            aiBtn?.text = if (aiOn) world.crashThresholdText() else "ИИ: ВЫКЛ"
        }
        aiBtn = Overlay.button(this, world.crashThresholdText()) { toggleCrashAi() }
        panel.addView(Overlay.row(this,
            chipBtn("10", 10) { world.crashSetBet(it) },
            chipBtn("50", 50) { world.crashSetBet(it) },
            chipBtn("100", 100) { world.crashSetBet(it) },
            chipBtn("500", 500) { world.crashSetBet(it) }
        ))
        panel.addView(Overlay.row(this,
            Overlay.button(this, "СТАРТ") { world.crashStart(); refreshPanels() },
            Overlay.button(this, "ЗАБРАТЬ") { world.crashCashout(); refreshPanels() },
            Overlay.button(this, "ПОРОГ-") { world.crashAdjustThreshold(-0.2); if (aiOn) toggleCrashAi() },
            Overlay.button(this, "ПОРОГ+") { world.crashAdjustThreshold(0.2); if (aiOn) toggleCrashAi() },
            aiBtn!!, exitBtn()
        ))
        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["crash"] = panel
    }

    private fun buildBaccaratPanel(root: LinearLayout) {
        var bet = 50L
        var type = "banker"
        var aiOn = false
        val panel = Overlay.root(this)
        val info = Overlay.label(this, "СТАВКА: 50   НА: БАНКИР (0.95:1)", 13f, 0xFF9AA3B5.toInt())

        fun refreshInfo() {
            val tn = when (type) {
                "player" -> "ИГРОК (1:1)"
                "banker" -> "БАНКИР (0.95:1)"
                else -> "НИЧЬЯ (8:1)"
            }
            info.text = "СТАВКА: $bet   НА: $tn" + (if (aiOn) "   ИИ ИГРАЕТ" else "")
        }
        refreshInfo()

        val typeButtons = ArrayList<Pair<Button, String>>()
        fun typeBtn(t: String, tt: String): Button {
            val b = Overlay.button(this, t) {
                type = tt
                world.bcSetBetType(tt)
                for (pair in typeButtons) {
                    pair.first.setBackgroundColor(if (pair.second == tt) 0xFF3D3212.toInt() else 0xFF1B1E27.toInt())
                }
                refreshInfo()
            }
            typeButtons.add(Pair(b, tt))
            return b
        }

        var aiBtn: Button? = null
        fun toggleAi() {
            aiOn = !aiOn
            world.bcSetAi(aiOn)
            aiBtn?.text = if (aiOn) "ИИ: ИГРАЕТ ЗА ТЕБЯ" else "ИИ: ВЫКЛ"
            refreshInfo()
        }
        aiBtn = Overlay.button(this, "ИИ: ВЫКЛ") { toggleAi() }

        panel.addView(Overlay.row(this, typeBtn("ИГРОК 1:1", "player"), typeBtn("БАНКИР 0.95:1", "banker"), typeBtn("НИЧЬЯ 8:1", "tie")))
        panel.addView(Overlay.row(this,
            chipBtn("10", 10) { bet = it; world.bcSetBet(it) },
            chipBtn("50", 50) { bet = it; world.bcSetBet(it) },
            chipBtn("100", 100) { bet = it; world.bcSetBet(it) },
            chipBtn("500", 500) { bet = it; world.bcSetBet(it) }
        ))
        panel.addView(info)
        panel.addView(Overlay.row(this,
            Overlay.button(this, "РАЗДАТЬ") { world.bcDeal(); refreshPanels() },
            Overlay.button(this, "ЕЩЁ РАЗ") { world.bcNew(); refreshPanels() },
            aiBtn!!, exitBtn()
        ))
        typeButtons[1].first.setBackgroundColor(0xFF3D3212.toInt())
        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["baccarat"] = panel
    }

    private fun buildVideoPokerPanel(root: LinearLayout) {
        var aiOn = false
        val panel = Overlay.root(this)
        panel.addView(Overlay.label(this, "Джек-пот: роял-флеш x250. Пара от валетов уже даёт x2.", 12f, 0xFF9AA3B5.toInt()))
        var aiBtn: Button? = null
        fun toggleAi() {
            aiOn = !aiOn
            world.vpSetAuto(aiOn)
            aiBtn?.text = if (aiOn) "АВТО ИИ: ИГРАЕТ" else "АВТО ИИ: ВЫКЛ"
        }
        aiBtn = Overlay.button(this, "АВТО ИИ: ВЫКЛ") { toggleAi() }
        panel.addView(Overlay.row(this,
            Overlay.button(this, "РАЗДАТЬ") { world.vpDeal(); refreshPanels() },
            Overlay.button(this, "ЗАМЕНИТЬ ПО ИИ") { world.vpDraw(); refreshPanels() },
            Overlay.button(this, "ЕЩЁ РАЗ") { world.vpNew(); refreshPanels() },
            aiBtn!!, exitBtn()
        ))
        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["videopoker"] = panel
    }

    override fun onBackPressed() {
        if (!world.walkState()) {
            backToHall()
            refreshPanels()
        } else {
            super.onBackPressed()
        }
    }
}
