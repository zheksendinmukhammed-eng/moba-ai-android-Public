package com.example.aioverlay.chess

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.example.aioverlay.CaptureResultHolder
import com.example.aioverlay.MainActivity
import com.example.aioverlay.screen.ScreenCaptureManager
import com.example.aioverlay.screen.ScreenControlService

/**
 * Минимальный шахматный «мод-меню»: маленькое окно, две кнопки.
 * «Доска» — выделить доску на экране, «ИИ» — включить/выключить бота.
 * Дальше всё автоматически: бот сам следит за доской, сам видит ход
 * соперника и сам тапает ответ. Офлайн, без API.
 */
class ChessOverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var engine: ChessEngine
    private lateinit var boardView: ChessBoardView
    private lateinit var status: TextView
    private lateinit var btnAi: Button
    private lateinit var calibRows: LinearLayout
    private lateinit var btnFlip: Button
    private var panelParams: WindowManager.LayoutParams? = null
    private var previewView: PreviewGridView? = null

    private var capture = ScreenCaptureManager(this)
    private var captureStarted = false

    private var aiOn = false
    private var synced = false
    private var botWhite = true
    private var gameOver = false
    private var startTicks = 0
    private var busy = false
    private var botThinking = false
    private var awaitingScreen = false
    private var awaitTicks = 0
    private var gen = 0
    private var boardRect: BoardReader.BoardRect? = null

    private var calibLeft = 0.06f
    private var calibTop = 0.28f
    private var calibRight = 0.94f
    private var calibBottom = 0.96f

    private val handler = Handler(Looper.getMainLooper())
    private val watcher = Runnable { tick() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        engine = ChessEngine()
        engine.reset()
        loadSavedRect()
        try {
            showPanel()
            updateStatus(if (boardRect == null) "Выдели доску кнопкой «Доска», потом включи ИИ" else "Доска сохранена. Включи ИИ")
        } catch (e: Exception) {
            android.util.Log.e("ChessBot", "init failed", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        return START_NOT_STICKY
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Шахматный бот", NotificationManager.IMPORTANCE_LOW
        ).apply { setShowBadge(false) }
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentTitle("Шахматный бот активен")
            .setContentText("Офлайн, без API")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun panelBackground(): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor("#F0161B22"))
        cornerRadius = dp(16).toFloat()
    }

    private fun buttonBackground(color: String): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(10).toFloat()
    }

    private fun makeButton(text: String, bg: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 11f
            background = buttonBackground(bg)
            setOnClickListener { onClick() }
        }

    @SuppressLint("ClickableViewAccessibility")
    private fun showPanel() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panelBackground()
            setPadding(dp(10), dp(6), dp(10), dp(10))
        }

        val title = TextView(this).apply {
            text = "♛ Шах-бот"
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
        }
        val reset = TextView(this).apply {
            text = "↺"
            setTextColor(Color.parseColor("#9FB4D8"))
            textSize = 16f
            setPadding(dp(10), dp(2), dp(10), dp(2))
            setOnClickListener { resetGame() }
        }
        val close = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#E57373"))
            textSize = 16f
            setPadding(dp(4), dp(2), dp(6), dp(2))
            setOnClickListener {
                aiOn = false
                gen++
                handler.removeCallbacks(watcher)
                exitCalibration()
                stopSelf()
            }
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(reset)
            addView(close)
        }
        root.addView(titleRow)

        boardView = ChessBoardView(this).apply {
            pieceAt = { sq -> engine.board[sq] }
            onSquareTap = null
        }
        root.addView(
            boardView,
            LinearLayout.LayoutParams(dp(164), dp(164)).apply {
                topMargin = dp(6)
                gravity = Gravity.CENTER_HORIZONTAL
            }
        )

        status = TextView(this).apply {
            setTextColor(Color.parseColor("#DDE3EE"))
            textSize = 12f
            setPadding(dp(4), dp(6), dp(4), dp(2))
        }
        root.addView(status)

        val btnBoard = makeButton("📐 Доска", "#2979FF") { toggleCalibration() }
        btnAi = makeButton("ИИ: ВЫКЛ", "#1E242E") { toggleAi() }
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(
            btnBoard,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        btnRow.addView(
            btnAi,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(
            btnRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(6) }
        )

        calibRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        calibRows.addView(seekRow("Левый край", calibLeft) { v ->
            calibLeft = (v / 100f).coerceIn(0f, calibRight - 0.2f)
            refreshPreview()
        })
        calibRows.addView(seekRow("Верх", calibTop) { v ->
            calibTop = (v / 100f).coerceIn(0f, calibBottom - 0.2f)
            refreshPreview()
        })
        calibRows.addView(seekRow("Правый край", calibRight) { v ->
            calibRight = (v / 100f).coerceIn(calibLeft + 0.2f, 1f)
            refreshPreview()
        })
        calibRows.addView(seekRow("Низ", calibBottom) { v ->
            calibBottom = (v / 100f).coerceIn(calibTop + 0.2f, 1f)
            refreshPreview()
        })
        btnFlip = makeButton(flipLabel(), "#1E242E") {
            boardView.flipped = !boardView.flipped
            btnFlip.text = flipLabel()
            refreshPreview()
        }
        calibRows.addView(
            btnFlip,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4) }
        )
        val calibBtnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        calibBtnRow.addView(
            makeButton("✓ Готово", "#2E7D32") { finishCalibration(true) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        calibBtnRow.addView(
            makeButton("✕ Отмена", "#1E242E") { finishCalibration(false) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        calibRows.addView(
            calibBtnRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(6) }
        )
        root.addView(
            calibRows,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4) }
        )

        panelParams = WindowManager.LayoutParams(
            dp(216),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(40)
        }
        wm.addView(root, panelParams)

        var downX = 0f
        var downY = 0f
        titleRow.setOnTouchListener { _, event ->
            val params = panelParams ?: return@setOnTouchListener true
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    params.x += (event.rawX - downX).toInt()
                    params.y += (event.rawY - downY).toInt()
                    downX = event.rawX; downY = event.rawY
                    wm.updateViewLayout(root, params)
                    true
                }
                else -> false
            }
        }
    }

    private fun flipLabel(): String =
        if (boardView.flipped) "⇅ Доска перевёрнута: ДА" else "⇅ Доска перевёрнута: НЕТ"

    private fun seekRow(label: String, initial: Float, onChange: (Int) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val text = TextView(this).apply {
            text = "$label: ${(initial * 100).toInt()}%"
            setTextColor(Color.parseColor("#8A93A5"))
            textSize = 11f
        }
        val seek = SeekBar(this).apply {
            max = 100
            progress = (initial * 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    onChange(value)
                    text.text = "$label: $value%"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }
        row.addView(text)
        row.addView(seek)
        return row
    }

    // ---------- Калибровка ----------

    private fun toggleCalibration() {
        if (previewView?.parent != null) {
            finishCalibration(false)
        } else {
            enterCalibration()
        }
    }

    private fun enterCalibration() {
        if (!CaptureResultHolder.isReady) {
            updateStatus("✗ Сначала дай запись экрана в приложении (шаг 2)")
            return
        }
        ensureCapture()
        val saved = boardRect
        if (saved != null) {
            calibLeft = saved.leftF
            calibTop = saved.topF
            calibRight = saved.rightF
            calibBottom = saved.bottomF
        }
        if (previewView?.parent == null) {
            val view = PreviewGridView(this).apply {
                rectGetter = {
                    BoardReader.BoardRect(calibLeft, calibTop, calibRight, calibBottom, boardView.flipped)
                }
            }
            previewView = view
            val params = WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            try {
                wm.addView(view, params)
            } catch (e: Exception) {
                android.util.Log.e("ChessBot", "preview add failed", e)
                previewView = null
            }
        }
        calibRows.visibility = View.VISIBLE
        updateStatus("Двигай ползунки: сетка ровно на 64 клетки. Затем «✓ Готово».")
    }

    private fun refreshPreview() {
        try {
            previewView?.invalidate()
        } catch (e: Exception) { }
    }

    private fun finishCalibration(save: Boolean) {
        if (save) {
            val prefs = getSharedPreferences(CALIB_PREFS, Context.MODE_PRIVATE)
            prefs.edit()
                .putFloat("left", calibLeft)
                .putFloat("top", calibTop)
                .putFloat("right", calibRight)
                .putFloat("bottom", calibBottom)
                .putBoolean("flipped", boardView.flipped)
                .apply()
            boardRect = BoardReader.BoardRect(
                calibLeft, calibTop, calibRight, calibBottom, boardView.flipped
            )
            synced = false
            startTicks = 0
            gen++
        }
        exitCalibration()
        updateStatus(if (save) "Доска сохранена ✓. Открой партию и включи ИИ." else "Калибровка отменена.")
    }

    private fun exitCalibration() {
        val view = previewView
        previewView = null
        try {
            if (view != null && view.parent != null) wm.removeView(view)
        } catch (e: Exception) { }
        if (::calibRows.isInitialized) calibRows.visibility = View.GONE
    }

    private fun loadSavedRect() {
        val prefs = getSharedPreferences(CALIB_PREFS, Context.MODE_PRIVATE)
        if (prefs.contains("left")) {
            boardRect = BoardReader.BoardRect(
                prefs.getFloat("left", 0.06f),
                prefs.getFloat("top", 0.28f),
                prefs.getFloat("right", 0.94f),
                prefs.getFloat("bottom", 0.96f),
                prefs.getBoolean("flipped", false)
            )
            boardView.flipped = prefs.getBoolean("flipped", false)
        }
    }

    private fun ensureCapture() {
        if (captureStarted) return
        if (!CaptureResultHolder.isReady) return
        captureStarted = true
        try {
            capture.start(CaptureResultHolder.resultCode, CaptureResultHolder.data!!)
        } catch (e: Exception) {
            android.util.Log.e("ChessBot", "capture start failed", e)
            captureStarted = false
            updateStatus("✗ Запись экрана не началась — дай разрешение заново (шаг 2)")
        }
    }

    // ---------- ИИ ----------

    private fun toggleAi() {
        aiOn = !aiOn
        gen++
        btnAi.text = if (aiOn) "ИИ: ВКЛ ✓" else "ИИ: ВЫКЛ"
        btnAi.background = buttonBackground(if (aiOn) "#2E7D32" else "#1E242E")
        if (aiOn) {
            if (boardRect == null) {
                aiOn = false
                btnAi.text = "ИИ: ВЫКЛ"
                btnAi.background = buttonBackground("#1E242E")
                updateStatus("Сначала выдели доску кнопкой «Доска»")
                return
            }
            if (!captureStarted && CaptureResultHolder.isReady) ensureCapture()
            startTicks = 0
            awaitingScreen = false
            updateStatus(if (synced) "ИИ включён. Следлю за доской…" else "ИИ включён. Открой партию с начальной расстановкой")
            handler.removeCallbacks(watcher)
            handler.postDelayed(watcher, 500)
        } else {
            handler.removeCallbacks(watcher)
            updateStatus("ИИ выключен")
        }
    }

    private fun resetGame() {
        gen++
        engine.reset()
        gameOver = false
        synced = false
        startTicks = 0
        awaitingScreen = false
        awaitTicks = 0
        botThinking = false
        boardView.lastFrom = -1
        boardView.lastTo = -1
        boardView.hintFrom = -1
        boardView.hintTo = -1
        boardView.invalidate()
        updateStatus(if (aiOn) "Сброшено. Жду начальную расстановку…" else "Сброшено")
    }

    private fun tick() {
        if (!aiOn) return
        handler.postDelayed(watcher, 2000)
        if (busy || botThinking) return
        if (boardRect == null) return
        if (!CaptureResultHolder.isReady) {
            updateStatus("✗ Нет записи экрана — шаг 2 в приложении")
            return
        }
        ensureCapture()
        if (!captureStarted) return
        busy = true
        val rect = boardRect!!
        val myGen = gen
        Thread {
            val bmp = try { capture.capture() } catch (e: Exception) { null }
            val occ = bmp?.let { BoardReader.readOccupancy(it, rect) }
            handler.post {
                busy = false
                if (aiOn && myGen == gen) onScreen(occ)
            }
        }.start()
    }

    private fun onScreen(occ: IntArray?) {
        if (occ == null) {
            updateStatus("Не вижу доску — проверь выделение и запись экрана")
            return
        }
        if (!synced) {
            if (occ.contentEquals(engine.occupancy())) {
                startTicks++
                if (startTicks >= 2) {
                    synced = true
                    botWhite = true
                    updateStatus("Начало партии ✓. Играю белыми…")
                    botMove()
                } else {
                    updateStatus("Вижу начальную расстановку…")
                }
            } else {
                val move = engine.inferMove(engine.occupancy(), occ)
                if (move != null) {
                    engine.make(move)
                    synced = true
                    botWhite = false
                    markLast(move)
                    updateStatus("Соперник: ${engine.sqName(move.from)}→${engine.sqName(move.to)}. Думаю…")
                    botMove()
                } else {
                    startTicks = 0
                    updateStatus("Жду партию: открой доску с начальной расстановкой")
                }
            }
            return
        }
        if (occ.contentEquals(engine.occupancy())) {
            if (awaitingScreen) {
                awaitingScreen = false
                awaitTicks = 0
            }
            if (!gameOver) {
                val myTurn = engine.whiteToMove == botWhite
                if (myTurn && !botThinking) botMove() else if (!myTurn) updateStatus("Ход соперника…")
            }
            return
        }
        if (awaitingScreen) {
            awaitTicks++
            if (awaitTicks > 6) {
                awaitingScreen = false
                awaitTicks = 0
            } else {
                return
            }
        }
        val move = engine.inferMove(engine.occupancy(), occ)
        if (move == null) {
            updateStatus("Ход не распознан, пробую снова…")
            return
        }
        engine.make(move)
        markLast(move)
        updateStatus("Соперник: ${engine.sqName(move.from)}→${engine.sqName(move.to)}. Думаю…")
        botMove()
    }

    private fun botMove() {
        if (gameOver || botThinking) return
        botThinking = true
        updateStatus("ИИ думает…")
        val snap = engine.snapshot()
        val myGen = gen
        Thread {
            val best = try { snap.bestMove(1200) } catch (e: Exception) { null }
            handler.post {
                botThinking = false
                if (aiOn && myGen == gen) onBest(best)
            }
        }.start()
    }

    private fun onBest(best: ChessEngine.Move?) {
        if (best == null) {
            checkEnd()
            return
        }
        engine.make(best)
        markLast(best)
        if (checkEnd()) return
        val notation = "${engine.sqName(best.from)} → ${engine.sqName(best.to)}"
        val acc = ScreenControlService.instance
        if (acc == null) {
            setStatusSafe("Тапы выключены (шаг 4). Сходи сам: $notation")
            return
        }
        val from = squareCenter(best.from)
        val to = squareCenter(best.to)
        setStatusSafe("ИИ: $notation")
        awaitingScreen = true
        awaitTicks = 0
        try {
            acc.tap(from.first, from.second) { ok1 ->
                handler.postDelayed({
                    if (!aiOn) return@postDelayed
                    acc.tap(to.first, to.second) { ok2 ->
                        handler.post {
                            if (!ok1 || !ok2) {
                                awaitingScreen = false
                                setStatusSafe("Тап не прошёл — сходи сам: $notation")
                                return@post
                            }
                            if (best.promo != 0) tapPromotion(best, acc)
                            else setStatusSafe("Сделал ход: $notation. Ход соперника…")
                        }
                    }
                }, 400)
            }
        } catch (e: Exception) {
            awaitingScreen = false
            setStatusSafe("Тап не удался — сходи сам: $notation")
        }
    }

    private fun tapPromotion(best: ChessEngine.Move, acc: ScreenControlService) {
        handler.postDelayed({
            if (!aiOn) return@postDelayed
            try {
                val metrics = android.util.DisplayMetrics()
                wm.defaultDisplay.getRealMetrics(metrics)
                val cellH = (boardRect!!.bottomF - boardRect!!.topF) * metrics.heightPixels / 8f
                var sr = best.to / 8
                if (boardRect!!.flipped) sr = 7 - sr
                val dir = if (sr <= 3) 1 else -1
                val qr = (sr + dir).coerceIn(0, 7)
                val y = boardRect!!.topF * metrics.heightPixels + (qr + 0.5f) * cellH
                val x = squareCenter(best.to).first
                acc.tap(x, y) { }
            } catch (e: Exception) { }
            setStatusSafe("Сделал ход (ферзь). Ход соперника…")
        }, 700)
    }

    private fun checkEnd(): Boolean {
        val legal = engine.legalMoves()
        if (legal.isNotEmpty()) return false
        gameOver = true
        updateStatus(
            if (engine.inCheck(engine.whiteToMove)) {
                if (engine.whiteToMove) "☠ Мат — победили чёрные" else "☠ Мат — победили белые"
            } else "🤝 Пат — ничья. Жми ↺ для новой партии"
        )
        return true
    }

    private fun markLast(move: ChessEngine.Move?) {
        boardView.lastFrom = move?.from ?: -1
        boardView.lastTo = move?.to ?: -1
        boardView.invalidate()
    }

    private fun squareCenter(sq: Int): Pair<Float, Float> {
        val rect = boardRect!!
        val metrics = android.util.DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(metrics)
        val left = rect.leftF * metrics.widthPixels
        val top = rect.topF * metrics.heightPixels
        val cellW = (rect.rightF - rect.leftF) * metrics.widthPixels / 8f
        val cellH = (rect.bottomF - rect.topF) * metrics.heightPixels / 8f
        var r = sq / 8
        var f = sq % 8
        if (rect.flipped) {
            r = 7 - r
            f = 7 - f
        }
        return Pair(left + (f + 0.5f) * cellW, top + (r + 0.5f) * cellH)
    }

    private fun setStatusSafe(text: String) {
        try {
            if (::status.isInitialized) status.text = text
        } catch (e: Exception) { }
    }

    private fun updateStatus(text: String) = setStatusSafe(text)

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        aiOn = false
        gen++
        handler.removeCallbacks(watcher)
        exitCalibration()
        capture.stop()
        if (::boardView.isInitialized && boardView.parent != null) {
            wm.removeView(boardView.rootView)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "chess_channel"
        private const val NOTIF_ID = 44
        private const val CALIB_PREFS = "chess_calibration"
    }
}
