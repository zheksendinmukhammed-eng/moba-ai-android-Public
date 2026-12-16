package eng.zheksendin.casino3d

import android.os.Bundle
import android.graphics.Typeface
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

class Casino3DActivity : com.badlogic.gdx.backends.android.AndroidApplication() {

    private lateinit var world: World
    private lateinit var bal: TextView
    private lateinit var msg: TextView
    private lateinit var walkPanel: LinearLayout
    private val gamePanels = HashMap<String, LinearLayout>()
    private lateinit var playBtn: Button
    private lateinit var logPanel: FrameLayout
    private lateinit var logText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val self = this
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val sw = java.io.StringWriter()
            throwable.printStackTrace(java.io.PrintWriter(sw))
            val text = throwable.javaClass.name + "\n" + (throwable.message ?: "") + "\n" + sw.toString().take(2500)
            try {
                val dir = getExternalFilesDir(null)
                if (dir != null) java.io.File(dir, "crash.txt").writeText(text)
            } catch (t: Throwable) {}
            runOnUiThread {
                try {
                    val scr = FrameLayout(self)
                    scr.setBackgroundColor(0xEE101418.toInt())
                    scr.isClickable = true
                    val tv = TextView(self)
                    tv.text = "ОШИБКА ИГРЫ (пришли скрин):\n\n$text"
                    tv.setTextColor(0xFFFF5252.toInt())
                    tv.textSize = 9f
                    tv.setPadding(16, 16, 16, 16)
                    tv.movementMethod = android.text.method.ScrollingMovementMethod()
                    scr.addView(tv, FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT))
                    self.addContentView(scr, android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT))
                } catch (t: Throwable) {}
            }
        }
        world = World()
        val cfg = com.badlogic.gdx.backends.android.AndroidApplicationConfiguration()
        cfg.r = 8; cfg.g = 8; cfg.b = 8; cfg.a = 8
        cfg.useAccelerometer = false
        cfg.useCompass = false
        cfg.useRotationVectorSensor = false
        initialize(world, cfg)

        val root = FrameLayout(this)

        val top = LinearLayout(this)
        top.orientation = LinearLayout.VERTICAL
        top.background = Overlay.panelBg(this, 0xB310131C.toInt(), 0xFFE8C15A.toInt(), 0x33)
        top.setPadding(12, 5, 12, 5)
        top.isClickable = true
        bal = Overlay.label(this, "", 14f, 0xFFE8C15A.toInt())
        msg = Overlay.label(this, "", 12f, 0xFFB9C1D0.toInt())
        top.addView(bal)
        top.addView(msg)

        val bottom = LinearLayout(this)
        bottom.orientation = LinearLayout.VERTICAL
        bottom.background = Overlay.panelBg(this, 0xB310131C.toInt(), 0xFFE8C15A.toInt(), 0x55)
        bottom.setPadding(6, 4, 6, 6)
        bottom.isClickable = true

        walkPanel = LinearLayout(this)
        walkPanel.orientation = LinearLayout.HORIZONTAL
        walkPanel.isClickable = true
        playBtn = Overlay.button(this, "ИГРАТЬ") { }
        playBtn.visibility = android.view.View.GONE
        walkPanel.addView(playBtn, LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(6, 2, 6, 2) })

        bottom.addView(walkPanel)
        buildRoulettePanel(bottom)
        buildBlackjackPanel(bottom)
        buildPokerPanel(bottom)
        buildSlotsPanel(bottom)
        buildCrashPanel(bottom)
        buildBaccaratPanel(bottom)
        buildVideoPokerPanel(bottom)

        root.addView(top, FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(bottom, FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        Overlay.show(this, root)

        buildLogConsole(root)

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
                world.addLog("MSG: " + text)
                msg.text = text
                msg.setTextColor(color)
            }
        }

        world.onState = { runOnUiThread { refreshPanels() } }
        world.onUi = { runOnUiThread { refreshPanels() } }

        refreshPanels()
        refreshBalance()
    }

    private fun refreshBalance() {
        bal.text = "БАНК: " + Bank3D.balance(this)
    }

    private fun refreshMsg() {
        val cur = world.currentPlay()
        when (cur) {
            "blackjack" -> { msg.text = world.bjMsg; msg.setTextColor(0xFFFFFFFF.toInt()) }
            "poker" -> { msg.text = world.pkMsg; msg.setTextColor(0xFFFFFFFF.toInt()) }
            "slots" -> { msg.text = world.slotsMsg; msg.setTextColor(0xFFFFFFFF.toInt()) }
            "crash" -> { msg.text = world.crashMsg; msg.setTextColor(0xFFFFFFFF.toInt()) }
            "baccarat" -> { msg.text = world.bcMsg; msg.setTextColor(0xFFFFFFFF.toInt()) }
            "videopoker" -> { msg.text = world.vpMsg; msg.setTextColor(0xFFFFFFFF.toInt()) }
        }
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
        if (world.loading) {
            val st = world.modelsStatus()
            if (st.contains("ОШИБКА")) {
                msg.text = "ЗАГРУЗКА ЗАЛА... $st"
                msg.setTextColor(0xFFFF5252.toInt())
            } else {
                msg.text = "ЗАГРУЗКА 3D-ЗАЛА..."
                msg.setTextColor(0xFFFFD54F.toInt())
            }
        } else if (cur == null && world.walkState()) {
            val st = world.modelsStatus()
            msg.text = "ТАП В ИГРЕ = ДЕЙСТВИЕ. Полоса снизу — ставки и ИИ. | $st"
            msg.setTextColor(if (st.contains("ОШИБКА")) 0xFFFF5252.toInt() else 0xFF9AA3B5.toInt())
        }
        refreshMsg()
        refreshBalance()
    }

    private fun exitBtn(): Button = Overlay.button(this, "В ЗАЛ") { backToHall() }

    private fun buildLogConsole(root: FrameLayout) {
        logPanel = FrameLayout(this)
        logPanel.setBackgroundColor(0xF50B0E12.toInt())
        logPanel.isClickable = true
        logPanel.visibility = android.view.View.GONE

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        logText = TextView(this)
        logText.setTextColor(0xFFB9F6CA.toInt())
        logText.textSize = 8f
        logText.setPadding(10, 10, 10, 10)
        logText.movementMethod = android.text.method.ScrollingMovementMethod()
        val scroll = android.widget.ScrollView(this)
        scroll.addView(logText)
        col.addView(scroll, LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val copy = Overlay.button(this, "КОПИРОВАТЬ ЛОГ") {
            try {
                val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("casino3d_log", logText.text))
                msg.text = "ЛОГ СКОПИРОВАН — ВСТАВЬ В ЧАТ"
                msg.setTextColor(0xFFB9F6CA.toInt())
            } catch (t: Throwable) {}
        }
        val close = Overlay.button(this, "ЗАКРЫТЬ") { logPanel.visibility = android.view.View.GONE }
        row.addView(copy, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(close, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(row)
        logPanel.addView(col, FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(logPanel, FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT))

        val logBtn = Button(this)
        logBtn.text = "ЛОГ"
        logBtn.textSize = 9f
        logBtn.setTextColor(0xFFE8C15A.toInt())
        logBtn.setTypeface(Typeface.DEFAULT_BOLD)
        logBtn.minimumHeight = 0
        logBtn.minimumWidth = 0
        logBtn.setPadding(8, 2, 8, 2)
        logBtn.setOnClickListener {
            logText.text = world.logLines.joinToString("\n") + "\n\nСТАТУС: " + world.modelsStatus()
            logText.scrollTo(0, 0)
            logPanel.visibility = android.view.View.VISIBLE
        }
        root.addView(logBtn, FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.END or Gravity.TOP).apply { setMargins(0, 4, 6, 0) })
    }

    private fun chipBtn(t: String, v: Long, fn: (Long) -> Unit): Button {
        return Overlay.button(this, t) {
            fn(v)
            refreshBalance()
        }
    }

    private fun buildRoulettePanel(root: LinearLayout) {
        var selType = "red"
        var selNum = 17
        var aiOn = false

        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.isClickable = true
        val info = Overlay.label(this, "", 12f, 0xFF9AA3B5.toInt())

        fun typeLabel(): String = when {
            aiOn -> "ИИ САМ"
            selType == "num" -> "ЧИСЛО $selNum (×36)"
            selType == "red" -> "КРАСНОЕ (×2)"
            selType == "black" -> "ЧЁРНОЕ (×2)"
            selType == "even" -> "ЧЁТНЫЕ (×2)"
            selType == "odd" -> "НЕЧЁТНЫЕ (×2)"
            selType == "low" -> "1-18 (×2)"
            selType == "high" -> "19-36 (×2)"
            selType == "d1" -> "1-12 (×3)"
            selType == "d2" -> "13-24 (×3)"
            else -> "25-36 (×3)"
        }

        fun refreshInfo() {
            info.text = "ТАП ПО СТОЛУ = КРУТИТЬ (50). СТАВКА: " + typeLabel()
        }
        refreshInfo()

        val typeButtons = ArrayList<Pair<Button, String>>()
        fun typeBtn(t: String, type: String): Button {
            val b = Overlay.button(this, t) {
                selType = type
                for (pair in typeButtons) {
                    pair.first.setBackgroundColor(if (pair.second == type) 0xFF3D3212.toInt() else 0xE6222A3A.toInt())
                }
                refreshInfo()
            }
            typeButtons.add(Pair(b, type))
            return b
        }

        var numBtn: Button? = null
        fun cycleNum() {
            selNum = (selNum + 1) % 37
            numBtn?.text = "№: $selNum"
            refreshInfo()
        }
        numBtn = Overlay.button(this, "№: 17") { cycleNum() }

        var aiBtn: Button? = null
        fun toggleAi() {
            aiOn = !aiOn
            aiBtn?.text = if (aiOn) "ИИ: СТАВИТ САМ" else "ИИ: ВЫКЛ"
            refreshInfo()
        }
        aiBtn = Overlay.button(this, "ИИ: ВЫКЛ") { toggleAi() }

        world.rouletteSpin = { bet ->
            if (aiOn) world.spinRoulette(bet, -1, "", true)
            else if (selType == "num") world.spinRoulette(bet, selNum, "", false)
            else world.spinRoulette(bet, -1, selType, false)
        }

        panel.addView(info)
        panel.addView(Overlay.row(this, typeBtn("КРАС", "red"), typeBtn("ЧЁРН", "black"), typeBtn("ЧЁТ", "even"), typeBtn("НЕЧ", "odd")))
        panel.addView(Overlay.row(this, typeBtn("1-18", "low"), typeBtn("19-36", "high"), typeBtn("1-12", "d1"), typeBtn("13-24", "d2")))
        panel.addView(Overlay.row(this, typeBtn("25-36", "d3"), typeBtn("ЧИСЛО", "num"), numBtn!!, aiBtn!!))
        panel.addView(Overlay.row(this, exitBtn()))

        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["roulette"] = panel
    }

    private fun buildBlackjackPanel(root: LinearLayout) {
        var bet = 50L
        var aiOn = false

        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.isClickable = true
        val info = Overlay.label(this, "", 12f, 0xFF9AA3B5.toInt())

        fun refreshInfo() {
            info.text = "СТАВКА: $bet. ТАП = РАЗДАТЬ / ЕЩЁ (при ИИ выкл)"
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
        panel.addView(Overlay.row(this,
            Overlay.button(this, "ЕЩЁ") { world.bjHit() },
            Overlay.button(this, "ХВАТИТ") { world.bjStand() },
            Overlay.button(this, "×2") { world.bjDbl() },
            aiBtn!!
        ))
        panel.addView(info)
        panel.addView(Overlay.row(this,
            Overlay.button(this, "ЕЩЁ РАЗ") { world.bjNew() }, exitBtn()))

        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["blackjack"] = panel
    }

    private fun buildPokerPanel(root: LinearLayout) {
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.isClickable = true
        panel.addView(Overlay.label(this, "Анте 20. ТАП = РАЗДАТЬ / ЗАМЕНИТЬ ПО ИИ. Банк 80.", 12f, 0xFF9AA3B5.toInt()))
        panel.addView(Overlay.row(this,
            Overlay.button(this, "ЗАМЕНИТЬ ПО ИИ") { world.pokerDraw() },
            Overlay.button(this, "ЕЩЁ РАЗ") { world.pokerNew() },
            exitBtn()
        ))
        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["poker"] = panel
    }

    private fun buildSlotsPanel(root: LinearLayout) {
        var aiOn = false
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.isClickable = true
        var aiBtn: Button? = null
        fun toggleSlotsAi() {
            aiOn = !aiOn
            world.slotsSetAuto(aiOn)
            aiBtn?.text = if (aiOn) "АВТО ИИ: ИГРАЕТ" else "АВТО ИИ: ВЫКЛ"
        }
        aiBtn = Overlay.button(this, "АВТО ИИ: ВЫКЛ") { toggleSlotsAi() }
        panel.addView(Overlay.label(this, "ТАП ПО АВТОМАТУ = СПИН (10)", 12f, 0xFF9AA3B5.toInt()))
        panel.addView(Overlay.row(this,
            chipBtn("10", 10) { world.slotsSetBet(it) },
            chipBtn("50", 50) { world.slotsSetBet(it) },
            chipBtn("100", 100) { world.slotsSetBet(it) },
            aiBtn!!, exitBtn()
        ))
        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["slots"] = panel
    }

    private fun buildCrashPanel(root: LinearLayout) {
        var aiOn = false
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.isClickable = true
        var aiBtn: Button? = null
        fun toggleCrashAi() {
            aiOn = !aiOn
            world.crashSetAi(aiOn)
            aiBtn?.text = if (aiOn) world.crashThresholdText() else "ИИ: ВЫКЛ"
        }
        aiBtn = Overlay.button(this, world.crashThresholdText()) { toggleCrashAi() }
        panel.addView(Overlay.label(this, "ТАП ПО ЭКРАНУ = СТАРТ / ЗАБРАТЬ", 12f, 0xFF9AA3B5.toInt()))
        panel.addView(Overlay.row(this,
            chipBtn("10", 10) { world.crashSetBet(it) },
            chipBtn("50", 50) { world.crashSetBet(it) },
            chipBtn("100", 100) { world.crashSetBet(it) },
            Overlay.button(this, "ПОРОГ-") { world.crashAdjustThreshold(-0.2); if (aiOn) toggleCrashAi() },
            Overlay.button(this, "ПОРОГ+") { world.crashAdjustThreshold(0.2); if (aiOn) toggleCrashAi() }
        ))
        panel.addView(Overlay.row(this, aiBtn!!, exitBtn()))
        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["crash"] = panel
    }

    private fun buildBaccaratPanel(root: LinearLayout) {
        var bet = 50L
        var type = "banker"
        var aiOn = false
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.isClickable = true
        val info = Overlay.label(this, "", 12f, 0xFF9AA3B5.toInt())

        fun refreshInfo() {
            val tn = when (type) {
                "player" -> "ИГРОК (1:1)"
                "banker" -> "БАНКИР (0.95:1)"
                else -> "НИЧЬЯ (8:1)"
            }
            info.text = "СТАВКА: $bet  НА: $tn. ТАП = РАЗДАТЬ"
        }
        refreshInfo()

        val typeButtons = ArrayList<Pair<Button, String>>()
        fun typeBtn(t: String, tt: String): Button {
            val b = Overlay.button(this, t) {
                type = tt
                world.bcSetBetType(tt)
                for (pair in typeButtons) {
                    pair.first.setBackgroundColor(if (pair.second == tt) 0xFF3D3212.toInt() else 0xE6222A3A.toInt())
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

        panel.addView(Overlay.row(this, typeBtn("ИГРОК", "player"), typeBtn("БАНКИР", "banker"), typeBtn("НИЧЬЯ", "tie")))
        panel.addView(Overlay.row(this,
            chipBtn("10", 10) { bet = it; world.bcSetBet(it) },
            chipBtn("50", 50) { bet = it; world.bcSetBet(it) },
            chipBtn("100", 100) { bet = it; world.bcSetBet(it) },
            chipBtn("500", 500) { bet = it; world.bcSetBet(it) }
        ))
        panel.addView(Overlay.row(this,
            Overlay.button(this, "ЕЩЁ РАЗ") { world.bcNew() },
            aiBtn!!, exitBtn()
        ))
        panel.addView(info)
        typeButtons[1].first.setBackgroundColor(0xFF3D3212.toInt())
        root.addView(panel)
        panel.visibility = android.view.View.GONE
        gamePanels["baccarat"] = panel
    }

    private fun buildVideoPokerPanel(root: LinearLayout) {
        var aiOn = false
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.isClickable = true
        panel.addView(Overlay.label(this, "Роял x250. ТАП = РАЗДАТЬ / ЗАМЕНИТЬ ПО ИИ", 12f, 0xFF9AA3B5.toInt()))
        var aiBtn: Button? = null
        fun toggleAi() {
            aiOn = !aiOn
            world.vpSetAuto(aiOn)
            aiBtn?.text = if (aiOn) "АВТО ИИ: ИГРАЕТ" else "АВТО ИИ: ВЫКЛ"
        }
        aiBtn = Overlay.button(this, "АВТО ИИ: ВЫКЛ") { toggleAi() }
        panel.addView(Overlay.row(this,
            Overlay.button(this, "ЗАМЕНИТЬ ПО ИИ") { world.vpDraw() },
            Overlay.button(this, "ЕЩЁ РАЗ") { world.vpNew() },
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
