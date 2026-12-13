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
import android.widget.TextView
import com.example.aioverlay.CaptureResultHolder
import com.example.aioverlay.MainActivity
import com.example.aioverlay.chess.ChessEngine.Companion.QUEEN
import com.example.aioverlay.screen.ScreenCaptureManager
import com.example.aioverlay.screen.ScreenControlService

/**
 * Плавающий шахматный «мод-меню».
 * Два режима: своя доска против движка и «снайпер» — бот играет в любом
 * шахматном приложении: читает доску с экрана и сам тапает ответ.
 * Всё офлайн: движок внутри, без API и интернета.
 */
class ChessOverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var engine: ChessEngine
    private lateinit var boardView: ChessBoardView
    private lateinit var status: TextView
    private lateinit var btnBot: Button
    private lateinit var btnCalibrate: Button
    private lateinit var btnAuto: Button
    private lateinit var btnStep: Button
    private lateinit var btnBack: Button
    private lateinit var btnSniper: Button
    private var panelParams: WindowManager.LayoutParams? = null
    private var calibrationView: CalibrationView? = null

    private var capture = ScreenCaptureManager(this)
    private var captureStarted = false

    private var botSide = 0 // 0 выкл, 1 белые, -1 чёрные
    private var selected = -1
    private var thinking = false
    private var gameOver = false

    private var sniperMode = false
    private var engineStarted = false
    private var autoMove = true
    private var boardRect: BoardReader.BoardRect? = null

    private val handler = Handler(Looper.getMainLooper())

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
            updateStatus("Ход белых. Тапни фигуру, затем клетку.")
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
            .setContentText("Движок работает офлайн, без API")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun panelBackground(): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor("#F0161B22"))
        cornerRadius = dp(18).toFloat()
    }

    private fun buttonBackground(color: String): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(12).toFloat()
    }

    private fun makeButton(text: String, bg: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 12f
            background = buttonBackground(bg)
            setOnClickListener { onClick() }
        }

    @SuppressLint("ClickableViewAccessibility")
    private fun showPanel() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panelBackground()
            setPadding(dp(12), dp(8), dp(12), dp(12))
        }

        val title = TextView(this).apply {
            text = "♛ Шахматный бот"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
        }
        val close = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#E57373"))
            textSize = 17f
            setPadding(dp(14), dp(2), dp(6), dp(2))
            setOnClickListener { stopSelf() }
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(close)
        }
        root.addView(titleRow)

        boardView = ChessBoardView(this).apply {
            pieceAt = { sq -> engine.board[sq] }
            onSquareTap = { sq -> onSquareTap(sq) }
        }
        root.addView(
            boardView,
            LinearLayout.LayoutParams(dp(292), dp(292)).apply { topMargin = dp(8) }
        )

        status = TextView(this).apply {
            setTextColor(Color.parseColor("#DDE3EE"))
            textSize = 13f
            setPadding(dp(4), dp(6), dp(4), dp(2))
        }
        root.addView(status)

        btnBot = makeButton(botLabel(), "#1E242E") {
            botSide = when (botSide) { 0 -> -1; -1 -> 1; else -> 0 }
            btnBot.text = botLabel()
            gameOver = false
            updateStatus(currentStatus())
            if (!sniperMode) maybeBotMoves() else maybeSniperReply()
        }
        val btnHint = makeButton("Совет", "#2979FF") { showHint() }
        val row1 = horizontalRow(btnBot, btnHint)
        root.addView(row1, rowParams())

        val btnNew = makeButton("Новая игра", "#1E242E") { newGame() }
        val btnFlip = makeButton("⟳ Повернуть", "#1E242E") {
            boardView.flipped = !boardView.flipped
            boardView.invalidate()
        }
        root.addView(horizontalRow(btnNew, btnFlip), rowParams())

        btnCalibrate = makeButton("📐 Калибровка доски", "#1E242E") { startCalibration() }
        btnAuto = makeButton(autoLabel(), "#1E242E") {
            autoMove = !autoMove
            btnAuto.text = autoLabel()
        }
        root.addView(horizontalRow(btnCalibrate, btnAuto), rowParams())

        btnStep = makeButton("▶ Соперник сходил", "#2962FF") { onSniperStep() }
        btnBack = makeButton("← Своя доска", "#1E242E") { exitSniper() }
        root.addView(horizontalRow(btnStep, btnBack), rowParams())

        btnSniper = makeButton("🎯 Играть в другом приложении", "#2962FF") { enterSniper() }
        root.addView(
            btnSniper,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        )

        panelParams = WindowManager.LayoutParams(
            dp(316),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(40)
        }
        wm.addView(root, panelParams)

        setSniperVisibility(false)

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

    private fun horizontalRow(a: Button, b: Button): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(a, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }

    private fun rowParams(): LinearLayout.LayoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(4) }

    private fun setSniperVisibility(sniper: Boolean) {
        btnCalibrate.visibility = if (sniper) View.VISIBLE else View.GONE
        btnAuto.visibility = if (sniper) View.VISIBLE else View.GONE
        btnStep.visibility = if (sniper) View.VISIBLE else View.GONE
        btnBack.visibility = if (sniper) View.VISIBLE else View.GONE
        btnSniper.visibility = if (sniper) View.GONE else View.VISIBLE
    }

    private fun autoLabel(): String = if (autoMove) "Авто-ход: ВКЛ" else "Авто-ход: ВЫКЛ"

    // ---------- Режим «снайпер»: игра в другом приложении ----------

    private fun enterSniper() {
        sniperMode = true
        engineStarted = false
        engine.reset()
        selected = -1
        gameOver = false
        boardView.lastFrom = -1
        boardView.lastTo = -1
        boardView.hintFrom = -1
        boardView.hintTo = -1
        boardView.selected = -1
        boardView.targets = emptySet()
        boardView.invalidate()
        setSniperVisibility(true)
        val saved = boardRect
        updateStatus(
            if (saved == null)
                "1) Зайди в шахматное приложение и начни партию\n2) Жми «Калибровка» и растяни рамку по доске\n3) После каждого хода соперника жми «▶ Соперник сходил»"
            else
                "Калибровка сохранена ✓. Зайди в шахматное приложение, начни партию и жми «▶ Соперник сходил» после каждого хода соперника."
        )
    }

    private fun exitSniper() {
        removeCalibration()
        sniperMode = false
        engineStarted = false
        engine.reset()
        gameOver = false
        selected = -1
        boardView.lastFrom = -1
        boardView.lastTo = -1
        boardView.invalidate()
        setSniperVisibility(false)
        updateStatus("Ход белых. Тапни фигуру, затем клетку.")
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
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun startCalibration() {
        if (!CaptureResultHolder.isReady) {
            updateStatus("✗ Сначала дай запись экрана в приложении (шаг 2), затем калибровка")
            return
        }
        ensureCapture()
        if (calibrationView?.parent != null) return
        val saved = boardRect
        val view = CalibrationView(this).apply {
            if (saved != null) {
                leftF = saved.leftF
                topF = saved.topF
                rightF = saved.rightF
                bottomF = saved.bottomF
            }
            onDone = {
                saveRectFrom(this)
                removeCalibration()
                updateStatus("Доска откалибрована ✓. Начни партию в приложении и жми «▶ Соперник сходил».")
            }
        }
        calibrationView = view
        val params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        try {
            wm.addView(view, params)
        } catch (e: Exception) {
            android.util.Log.e("ChessBot", "calibration add failed", e)
            calibrationView = null
        }
    }

    private fun saveRectFrom(view: CalibrationView) {
        val prefs = getSharedPreferences(CALIB_PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putFloat("left", view.leftF)
            .putFloat("top", view.topF)
            .putFloat("right", view.rightF)
            .putFloat("bottom", view.bottomF)
            .putBoolean("flipped", boardView.flipped)
            .apply()
        boardRect = BoardReader.BoardRect(
            view.leftF, view.topF, view.rightF, view.bottomF, boardView.flipped
        )
    }

    private fun removeCalibration() {
        val view = calibrationView ?: return
        try {
            if (view.parent != null) wm.removeView(view)
        } catch (e: Exception) { }
        calibrationView = null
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

    private fun onSniperStep() {
        if (!sniperMode || thinking) return
        if (boardRect == null) {
            updateStatus("Сначала жми «📐 Калибровка доски»")
            return
        }
        ensureCapture()
        thinking = true
        updateStatus("Читаю доску…")
        Thread {
            val bmp = try { capture.capture() } catch (e: Exception) { null }
            val occ = bmp?.let { BoardReader.readOccupancy(it, boardRect!!) }
            handler.post { onOccupancyRead(occ) }
        }.start()
    }

    private fun onOccupancyRead(occ: IntArray?) {
        thinking = false
        if (occ == null) {
            updateStatus("✗ Доска не читается — проверь калибровку (рамка ровно по доске) и запись экрана")
            return
        }
        if (!engineStarted) {
            if (occ.contentEquals(engine.occupancy())) {
                engineStarted = true
                updateStatus("Позиция прочитана ✓. " +
                    if (botSide == 1) "Играю за белых…" else "Сходи (или пусть сойдёт соперник), затем «▶».")
                maybeSniperReply()
            } else {
                updateStatus("✗ Экран не совпадает с началом партии. Начни новую партию с начальной расстановки и нажми ▶")
            }
            return
        }
        val move = engine.inferMove(engine.occupancy(), occ)
        if (move == null) {
            updateStatus("✗ Ход не распознан. Дождись конца хода соперника и нажми ▶ ещё раз.")
            return
        }
        engine.make(move)
        boardView.lastFrom = move.from
        boardView.lastTo = move.to
        boardView.invalidate()
        updateStatus("Соперник: ${engine.sqName(move.from)}→${engine.sqName(move.to)}. Думаю…")
        maybeSniperReply()
    }

    private fun maybeSniperReply() {
        if (!engineStarted || gameOver || thinking) return
        if ((engine.whiteToMove && botSide != 1) || (!engine.whiteToMove && botSide != -1)) {
            updateStatus("Ход соперника — сходи в приложении и жми «▶».")
            return
        }
        thinking = true
        val snap = engine.snapshot()
        Thread {
            val best = try { snap.bestMove(900) } catch (e: Exception) { null }
            handler.post { onBotMoveComputed(best) }
        }.start()
    }

    private fun onBotMoveComputed(best: ChessEngine.Move?) {
        thinking = false
        if (best == null) {
            updateStatus(currentStatus())
            return
        }
        val notation = "${engine.sqName(best.from)} → ${engine.sqName(best.to)}"
        engine.make(best)
        boardView.lastFrom = best.from
        boardView.lastTo = best.to
        boardView.invalidate()
        if (currentGameEnded()) return
        if (best.promo != 0) {
            updateStatus("Превращение! Сходи сам: $notation (выбери ферзя), затем «▶».")
            return
        }
        if (!autoMove) {
            updateStatus("Сходи за бота: $notation")
            return
        }
        val acc = ScreenControlService.instance
        if (acc == null) {
            updateStatus("Тапы выключены (шаг 4). Сходи сам: $notation")
            return
        }
        val from = squareCenter(best.from)
        val to = squareCenter(best.to)
        try {
            acc.tap(from.first, from.second) { ok1 ->
                handler.postDelayed({
                    if (!gameOver) {
                        acc.tap(to.first, to.second) { ok2 ->
                            handler.post {
                                updateStatus(
                                    if (ok1 && ok2) "Сделал ход: $notation. Жду ход соперника, потом «▶»."
                                    else "Тап не прошёл. Сходи сам: $notation"
                                )
                            }
                        }
                    }
                }, 400)
            }
        } catch (e: Exception) {
            updateStatus("Тап не удался. Сходи сам: $notation")
        }
    }

    private fun squareCenter(sq: Int): Pair<Float, Float> {
        val rect = boardRect!!
        val wmService = getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
        val metrics = android.util.DisplayMetrics()
        wmService.defaultDisplay.getRealMetrics(metrics)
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

    private fun currentGameEnded(): Boolean {
        val legal = engine.legalMoves()
        if (legal.isNotEmpty()) return false
        gameOver = true
        updateStatus(
            if (engine.inCheck(engine.whiteToMove)) {
                if (engine.whiteToMove) "☠ Мат! Победили чёрные" else "☠ Мат! Победили белые"
            } else "🤝 Пат — ничья"
        )
        return true
    }

    // ---------- Обычный режим: своя доска ----------

    private fun botLabel(): String = when (botSide) {
        0 -> "Бот: ВЫКЛ"
        1 -> "Бот: за белых"
        else -> "Бот: за чёрных"
    }

    private fun onSquareTap(sq: Int) {
        if (sniperMode || thinking || gameOver) return
        val legal = engine.legalMoves()
        if (selected >= 0) {
            val options = legal.filter { it.from == selected && it.to == sq }
            if (options.isNotEmpty()) {
                val move = options.firstOrNull { it.promo == QUEEN } ?: options[0]
                selected = -1
                boardView.selected = -1
                boardView.targets = emptySet()
                applyMove(move)
                return
            }
        }
        val p = engine.board[sq]
        if (p != 0 && (p > 0) == engine.whiteToMove) {
            selected = sq
            boardView.selected = sq
            boardView.targets = legal.filter { it.from == sq }.map { it.to }.toSet()
            boardView.invalidate()
        } else {
            selected = -1
            boardView.selected = -1
            boardView.targets = emptySet()
            boardView.invalidate()
        }
    }

    private fun applyMove(move: ChessEngine.Move) {
        engine.make(move)
        boardView.lastFrom = move.from
        boardView.lastTo = move.to
        boardView.hintFrom = -1
        boardView.hintTo = -1
        boardView.invalidate()
        updateStatus(currentStatus())
        maybeBotMoves()
    }

    private fun currentStatus(): String {
        if (gameOver) return status.text.toString()
        val legal = engine.legalMoves()
        if (legal.isEmpty()) {
            gameOver = true
            return if (engine.inCheck(engine.whiteToMove)) {
                if (engine.whiteToMove) "☠ Мат! Победили чёрные" else "☠ Мат! Победили белые"
            } else "🤝 Пат — ничья"
        }
        val side = if (engine.whiteToMove) "белых" else "чёрных"
        val check = if (engine.inCheck(engine.whiteToMove)) " · ШАХ!" else ""
        return "Ход $side$check. Тапни фигуру, затем клетку."
    }

    private fun updateStatus(text: String) {
        try {
            if (::status.isInitialized) status.text = text
        } catch (e: Exception) { }
    }

    private fun maybeBotMoves() {
        if (sniperMode || gameOver || botSide == 0 || thinking) return
        if ((engine.whiteToMove && botSide == 1) || (!engine.whiteToMove && botSide == -1)) {
            botMove()
        }
    }

    private fun botMove() {
        thinking = true
        updateStatus("Бот думает…")
        val snap = engine.snapshot()
        Thread {
            val move = try { snap.bestMove(900) } catch (e: Exception) { null }
            handler.post {
                thinking = false
                if (move != null && !gameOver) {
                    applyMove(move)
                } else {
                    updateStatus(currentStatus())
                }
            }
        }.start()
    }

    private fun showHint() {
        if (thinking) return
        if (sniperMode && !engineStarted) {
            updateStatus("Сначала прочитай позицию кнопкой «▶»")
            return
        }
        thinking = true
        updateStatus("Ищу лучший ход…")
        val snap = engine.snapshot()
        Thread {
            val move = try { snap.bestMove(900) } catch (e: Exception) { null }
            handler.post {
                thinking = false
                if (move != null) {
                    boardView.hintFrom = move.from
                    boardView.hintTo = move.to
                    boardView.invalidate()
                    updateStatus("Совет: ${engine.sqName(move.from)} → ${engine.sqName(move.to)}")
                } else {
                    updateStatus(currentStatus())
                }
            }
        }.start()
    }

    private fun newGame() {
        engine.reset()
        gameOver = false
        thinking = false
        engineStarted = false
        selected = -1
        boardView.lastFrom = -1
        boardView.lastTo = -1
        boardView.hintFrom = -1
        boardView.hintTo = -1
        boardView.selected = -1
        boardView.targets = emptySet()
        boardView.invalidate()
        if (sniperMode) {
            updateStatus("Новая партия. Начни её в приложении и жми «▶ Соперник сходил».")
        } else {
            updateStatus("Ход белых. Тапни фигуру, затем клетку.")
            maybeBotMoves()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        removeCalibration()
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
