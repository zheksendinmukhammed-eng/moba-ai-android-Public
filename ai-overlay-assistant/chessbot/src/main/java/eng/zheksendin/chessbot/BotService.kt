package eng.zheksendin.chessbot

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
import eng.zheksendin.chessbot.chess.BoardReader
import eng.zheksendin.chessbot.chess.ChessEngine
import eng.zheksendin.chessbot.chess.DiagBoardView
import eng.zheksendin.chessbot.chess.PreviewGridView
import eng.zheksendin.chessbot.screen.ScreenCaptureManager
import eng.zheksendin.chessbot.screen.ScreenControlService

/**
 * Мини-окно шахматного бота: две кнопки («Сетка» и «ИИ»).
 * Дальше всё автоматически: бот читает доску с экрана, видит ход
 * соперника (фигура исчезла — появилась) и сам тапает ответ.
 * Полностью офлайн, без API.
 */
class BotService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var engine: ChessEngine
    private lateinit var status: TextView
    private lateinit var diagView: DiagBoardView
    private lateinit var readCounter: TextView
    private var lastRead: IntArray? = null
    private lateinit var btnAi: Button
    private lateinit var calibRows: LinearLayout
    private lateinit var btnFlip: Button
    private var panelParams: WindowManager.LayoutParams? = null
    private var previewView: PreviewGridView? = null
    private var rootView: LinearLayout? = null
    private var bubble: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var minimized = false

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

    private var games = 0
    private val historyKeys = ArrayList<String>()
    private val historyMoves = ArrayList<ChessEngine.Move>()
    private val bookMem = HashMap<String, IntArray>()

    private var calibLeft = 0f
    private var calibTop = 0.27f
    private var calibRight = 1f
    private var calibBottom = 0.8325f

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
        games = getSharedPreferences(XP_PREFS, Context.MODE_PRIVATE).getInt("games", 0)
        loadBook()
        try {
            showPanel()
            updateStatus(if (boardRect == null) "«Сетка» — выдели доску. ✕ — свернуть в пузырь (удерживай ✕, чтобы выйти)" else "Доска сохранена. Включи ИИ")
        } catch (e: Exception) {
            android.util.Log.e("ChessBot", "init failed", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        var started = false
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                startForeground(
                    NOTIF_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
                started = true
            } catch (e: Exception) {
                try {
                    startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                    started = true
                } catch (e2: Exception) { }
            }
        } else {
            startForeground(NOTIF_ID, notification)
            started = true
        }
        if (!started) stopSelf()
        return START_NOT_STICKY
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Chess Bot", NotificationManager.IMPORTANCE_LOW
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
            .setContentTitle("Chess Bot активен")
            .setContentText("Офлайн, без API")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun panelBackground(): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor("#F0161B22"))
        cornerRadius = dp(14).toFloat()
    }

    private fun buttonBackground(color: String): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(10).toFloat()
    }

    private fun makeButton(text: String, bg: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 10f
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
            text = "♛ Бот"
            setTextColor(Color.WHITE)
            textSize = 13f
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
                minimizeToBubble()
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

        status = TextView(this).apply {
            setTextColor(Color.parseColor("#DDE3EE"))
            textSize = 11f
            setPadding(dp(4), dp(6), dp(4), dp(2))
        }
        root.addView(status)

        diagView = DiagBoardView(this).apply {
            occGetter = { lastRead }
        }
        root.addView(
            diagView,
            LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(4)
            }
        )

        readCounter = TextView(this).apply {
            text = "Доска: —"
            setTextColor(Color.parseColor("#8A93A5"))
            textSize = 10f
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(4), dp(4), 0)
        }
        root.addView(readCounter)

        val btnGrid = makeButton("📐 Сетка", "#2979FF") { toggleCalibration() }
        btnAi = makeButton("ИИ: ВЫКЛ", "#1E242E") { toggleAi() }
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(
            btnGrid,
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
        btnFlip = makeButton(flipLabel(), "#1E242E") {
            boardViewFlip()
        }
        calibRows.addView(
            makeButton("🎯 Авто-доска", "#2979FF") { autoDetectBoard() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4) }
        )
        calibRows.addView(
            makeButton("✓ Доска настроена", "#2E7D32") { finishCalibration(true) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4) }
        )
        val calibBtnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        calibBtnRow.addView(
            makeButton("✕ Отмена", "#1E242E") { finishCalibration(false) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        calibBtnRow.addView(
            btnFlip,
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
            dp(176),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(40)
        }
        wm.addView(root, panelParams)
        rootView = root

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

    private var flipped = false

    // ---------- Сворачивание в пузырь ----------

    @SuppressLint("ClickableViewAccessibility")
    private fun minimizeToBubble() {
        exitCalibration()
        val root = rootView
        if (root != null) {
            try {
                if (root.parent != null) wm.removeView(root)
            } catch (e: Exception) { }
        }
        if (bubble == null) {
            bubble = TextView(this).apply {
                text = "♛"
                textSize = 20f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#E02E7D32"))
                }
            }
        }
        if (bubbleParams == null) {
            bubbleParams = WindowManager.LayoutParams(
                dp(46), dp(46),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dp(12)
                y = dp(120)
            }
        }
        val b = bubble!!
        try {
            if (b.parent == null) wm.addView(b, bubbleParams)
        } catch (e: Exception) {
            android.util.Log.e("ChessBot", "bubble add failed", e)
            return
        }
        minimized = true
        var downX = 0f
        var downY = 0f
        var moved = false
        var downAt = 0L
        b.setOnTouchListener { _, event ->
            val params = bubbleParams ?: return@setOnTouchListener true
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    moved = false
                    downAt = android.os.SystemClock.uptimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) moved = true
                    params.x += dx.toInt()
                    params.y += dy.toInt()
                    downX = event.rawX; downY = event.rawY
                    try { wm.updateViewLayout(b, params) } catch (e: Exception) { }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        if (android.os.SystemClock.uptimeMillis() - downAt > 600) {
                            closeService()
                        } else {
                            restorePanel()
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun restorePanel() {
        val b = bubble
        if (b != null) {
            try {
                if (b.parent != null) wm.removeView(b)
            } catch (e: Exception) { }
        }
        val root = rootView
        val params = panelParams
        if (root != null && params != null) {
            try {
                if (root.parent == null) wm.addView(root, params)
                minimized = false
            } catch (e: Exception) {
                android.util.Log.e("ChessBot", "restore failed", e)
            }
        }
    }

    private fun closeService() {
        aiOn = false
        gen++
        handler.removeCallbacks(watcher)
        stopSelf()
    }

    private fun removeWindows() {
        val root = rootView
        if (root != null) {
            try {
                if (root.parent != null) wm.removeView(root)
            } catch (e: Exception) { }
        }
        val b = bubble
        if (b != null) {
            try {
                if (b.parent != null) wm.removeView(b)
            } catch (e: Exception) { }
        }
    }

    private fun boardViewFlip() {
        flipped = !flipped
        btnFlip.text = flipLabel()
        refreshPreview()
    }

    private fun flipLabel(): String =
        if (flipped) "⇅ Перевёрнута: ДА" else "⇅ Перевёрнута: НЕТ"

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
            updateStatus("✗ Сначала шаг ② запись экрана в приложении")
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
                    BoardReader.BoardRect(calibLeft, calibTop, calibRight, calibBottom, flipped)
                }
                onRectChanged = { l, t, r, b ->
                    calibLeft = l
                    calibTop = t
                    calibRight = r
                    calibBottom = b
                    refreshPreview()
                }
            }
            previewView = view
            val wh = realScreen()
            val params = WindowManager.LayoutParams(
                wh[0],
                wh[1],
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
            }
            try {
                wm.addView(view, params)
            } catch (e: Exception) {
                android.util.Log.e("ChessBot", "preview add failed", e)
                previewView = null
            }
        }
        calibRows.visibility = View.VISIBLE
        val root = rootView
        if (root != null && root.parent != null) {
            try {
                wm.removeView(root)
                wm.addView(root, panelParams)
            } catch (e: Exception) { }
        }
        updateStatus("Тяни сетку пальцем — она двигается целиком; у края — тянется этот край. Затем «✓ Доска настроена».")
    }

    private fun refreshPreview() {
        try {
            previewView?.invalidate()
        } catch (e: Exception) { }
    }

    private fun realScreen(): IntArray {
        val metrics = android.util.DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(metrics)
        return intArrayOf(metrics.widthPixels, metrics.heightPixels)
    }

    private fun finishCalibration(save: Boolean) {
        if (save) {
            val prefs = getSharedPreferences(CALIB_PREFS, Context.MODE_PRIVATE)
            prefs.edit()
                .putFloat("left", calibLeft)
                .putFloat("top", calibTop)
                .putFloat("right", calibRight)
                .putFloat("bottom", calibBottom)
                .putBoolean("flipped", flipped)
                .apply()
            boardRect = BoardReader.BoardRect(
                calibLeft, calibTop, calibRight, calibBottom, flipped
            )
            synced = false
            startTicks = 0
            gen++
        }
        exitCalibration()
        updateStatus(if (save) "Доска сохранена ✓. Открой партию и включи ИИ." else "Отменено.")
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
            flipped = prefs.getBoolean("flipped", false)
            boardRect = BoardReader.BoardRect(
                prefs.getFloat("left", 0.06f),
                prefs.getFloat("top", 0.28f),
                prefs.getFloat("right", 0.94f),
                prefs.getFloat("bottom", 0.96f),
                flipped
            )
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
            updateStatus("✗ Запись экрана не началась — разреши заново (шаг ②)")
        }
    }

    /**
     * Автоопределение доски: ищет на скриншоте самый большой квадратный
     * блоб из двух цветов (светлые и тёмные клетки шахматной доски).
     */
    private fun autoDetectBoard() {
        updateStatus("Ищу доску на экране…")
        ensureCapture()
        if (!captureStarted) {
            updateStatus("✗ Сначала запись экрана (шаг ②)")
            return
        }
        Thread {
            var ok = false
            try {
                val bmp = capture.capture()
                if (bmp != null) {
                    val sw = 200
                    val sh = Math.max(1, (bmp.height.toDouble() / bmp.width * sw).toInt())
                    val lum = FloatArray(sw * sh)
                    for (y in 0 until sh) {
                        for (x in 0 until sw) {
                            val px = bmp.getPixel(x * bmp.width / sw, y * bmp.height / sh)
                            lum[y * sw + x] =
                                0.299f * android.graphics.Color.red(px) +
                                    0.587f * android.graphics.Color.green(px) +
                                    0.114f * android.graphics.Color.blue(px)
                        }
                    }
                    val hist = IntArray(32)
                    for (v in lum) hist[(v.toInt() / 8).coerceIn(0, 31)]++
                    var bin1 = -1
                    var n1 = -1
                    for (i in 0 until 32) if (hist[i] > n1) { n1 = hist[i]; bin1 = i }
                    var bin2 = -1
                    var n2 = -1
                    for (i in 0 until 32) {
                        if (Math.abs(i - bin1) <= 2) continue
                        if (hist[i] > n2) { n2 = hist[i]; bin2 = i }
                    }
                    val c1 = bin1 * 8f + 4f
                    val c2 = bin2 * 8f + 4f
                    if (bin2 < 0 || Math.abs(c1 - c2) < 24f || n2 < lum.size / 20) {
                        ok = false
                    } else {
                        val mask = BooleanArray(sw * sh)
                        for (i in lum.indices) {
                            mask[i] = Math.abs(lum[i] - c1) < 15f || Math.abs(lum[i] - c2) < 15f
                        }
                        val comp = IntArray(sw * sh) { -1 }
                        val queue = IntArray(sw * sh)
                        var bestSize = 0
                        var minx = 0; var maxx = 0; var miny = 0; var maxy = 0
                        var id = 0
                        for (start in 0 until sw * sh) {
                            if (!mask[start] || comp[start] >= 0) continue
                            var head = 0
                            var tail = 0
                            queue[tail++] = start
                            comp[start] = id
                            var size = 0
                            var bx1 = sw; var bx2 = -1; var by1 = sh; var by2 = -1
                            while (head < tail) {
                                val p = queue[head++]
                                size++
                                val x = p % sw
                                val y = p / sw
                                if (x < bx1) bx1 = x
                                if (x > bx2) bx2 = x
                                if (y < by1) by1 = y
                                if (y > by2) by2 = y
                                if (x > 0 && mask[p - 1] && comp[p - 1] < 0) { comp[p - 1] = id; queue[tail++] = p - 1 }
                                if (x < sw - 1 && mask[p + 1] && comp[p + 1] < 0) { comp[p + 1] = id; queue[tail++] = p + 1 }
                                if (y > 0 && mask[p - sw] && comp[p - sw] < 0) { comp[p - sw] = id; queue[tail++] = p - sw }
                                if (y < sh - 1 && mask[p + sw] && comp[p + sw] < 0) { comp[p + sw] = id; queue[tail++] = p + sw }
                            }
                            id++
                            if (size > bestSize) {
                                bestSize = size
                                minx = bx1; maxx = bx2; miny = by1; maxy = by2
                            }
                        }
                        val bw = maxx - minx + 1
                        val bh = maxy - miny + 1
                        val squareOk = Math.abs(bw - bh) <= 0.2f * Math.max(bw, bh)
                        val bigOk = bw >= sw * 0.35f && bh >= sh * 0.15f
                        val fillOk = bestSize >= 0.45f * bw * bh
                        if (squareOk && bigOk && fillOk) {
                            calibLeft = (minx / sw.toFloat()).coerceIn(0f, 1f)
                            calibRight = ((maxx + 1) / sw.toFloat()).coerceIn(calibLeft + 0.2f, 1f)
                            calibTop = (miny / sh.toFloat()).coerceIn(0f, 1f)
                            calibBottom = ((maxy + 1) / sh.toFloat()).coerceIn(calibTop + 0.2f, 1f)
                            ok = true
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("ChessBot", "auto detect failed", e)
            }
            val found = ok
            handler.post {
                refreshPreview()
                if (found) {
                    updateStatus(
                        "Доска найдена ✓ (сетка поставлена автоматически). " +
                            "Поправь пальцем если надо, затем «✓ Доска настроена»."
                    )
                } else {
                    updateStatus("Не нашёл доску — натяни сетку пальцем и жми «✓ Доска настроена»")
                }
            }
        }.start()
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
                updateStatus("Сначала выдели доску кнопкой «Сетка»")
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
        historyKeys.clear()
        historyMoves.clear()
        updateStatus(if (aiOn) "Сброшено. Жду начальную расстановку…" else "Сброшено")
    }

    private fun tick() {
        if (!aiOn) return
        handler.postDelayed(watcher, 2000)
        if (busy || botThinking) return
        if (boardRect == null) return
        if (!CaptureResultHolder.isReady) {
            updateStatus("✗ Нет записи экрана — шаг ② в приложении")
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
                lastRead = occ
                try { diagView.refresh() } catch (e: Exception) { }
                if (occ != null) {
                    val cur = engine.occupancy()
                    var m = 0
                    for (i in 0 until 64) if (occ[i] == cur[i]) m++
                    try { readCounter.text = "Доска: $m/64" } catch (e: Exception) { }
                } else {
                    try { readCounter.text = "Доска: не читается" } catch (e: Exception) { }
                }
                if (aiOn && myGen == gen) onScreen(occ)
            }
        }.start()
    }

    private fun onScreen(occ: IntArray?) {
        if (occ == null) {
            updateStatus("Не вижу доску — проверь сетку и запись экрана")
            return
        }
        if (!synced) {
            val startOcc = engine.occupancy()
            var mism = 0
            for (i in 0 until 64) if (occ[i] != startOcc[i]) mism++
            val matches = 64 - mism
            if (matches >= 61) {
                startTicks++
                if (startTicks >= 2) {
                    synced = true
                    botWhite = true
                    updateStatus("Начало партии ✓. Играю белыми…")
                    botMove()
                } else {
                    updateStatus("Начальная расстановка ($matches/64). Стартую…")
                }
            } else {
                val move = engine.inferMove(startOcc, occ)
                if (move != null) {
                    historyKeys.add(posKey())
                    engine.make(move)
                    historyMoves.add(move)
                    synced = true
                    botWhite = false
                    updateStatus("Соперник: ${engine.sqName(move.from)}→${engine.sqName(move.to)}. Думаю…")
                    botMove()
                } else {
                    startTicks = 0
                    updateStatus(
                        "Жду партию: доска $matches/64" +
                            if (matches < 56) " — сетка не по доске, настрой заново" else ""
                    )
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
            var d = 0
            val cur = engine.occupancy()
            for (i in 0 until 64) if (occ[i] != cur[i]) d++
            updateStatus("Ход не распознан (расхождение $d клеток), пробую снова…")
            return
        }
        historyKeys.add(posKey())
        engine.make(move)
        historyMoves.add(move)
        updateStatus("Соперник: ${engine.sqName(move.from)}→${engine.sqName(move.to)}. Думаю…")
        botMove()
    }

    // ---------- Опыт: чем больше побед, тем сильнее ----------

    private fun posKey(): String {
        val occ = engine.occupancy()
        val sb = StringBuilder(65)
        for (v in occ) sb.append(if (v == 1) 'W' else if (v == -1) 'B' else '.')
        sb.append(if (engine.whiteToMove) 'w' else 'b')
        return sb.toString()
    }

    private fun loadBook() {
        bookMem.clear()
        val text = getSharedPreferences(XP_PREFS, Context.MODE_PRIVATE).getString("book", "") ?: ""
        for (line in text.split("\n")) {
            val parts = line.trim().split(" ")
            if (parts.size == 4) {
                try {
                    bookMem[parts[0]] = intArrayOf(
                        parts[1].toInt(), parts[2].toInt(), parts[3].toInt()
                    )
                } catch (e: Exception) { }
            }
        }
    }

    private fun bookMove(): ChessEngine.Move? {
        val saved = bookMem[posKey()] ?: return null
        val candidates = engine.legalMoves().filter { it.from == saved[0] && it.to == saved[1] }
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { it.promo == saved[2] } ?: candidates[0]
    }

    private fun saveBook() {
        val prefs = getSharedPreferences(XP_PREFS, Context.MODE_PRIVATE)
        val lines = LinkedHashSet(
            (prefs.getString("book", "") ?: "").split("\n").filter { it.isNotBlank() }
        )
        val limit = minOf(historyKeys.size, 24)
        for (i in 0 until limit) {
            val m = historyMoves[i]
            lines.add("${historyKeys[i]} ${m.from} ${m.to} ${m.promo}")
        }
        val trimmed = lines.toList().takeLast(200)
        prefs.edit()
            .putString("book", trimmed.joinToString("\n"))
            .putInt("games", games)
            .apply()
        loadBook()
    }

    private fun botMove() {
        if (gameOver || botThinking) return
        botThinking = true
        val budget = 1200L + (games * 150L).coerceAtMost(1800L)
        val booked = bookMove()
        if (booked != null) {
            updateStatus("ИИ играет по опыту…")
            val myGen = gen
            handler.post {
                botThinking = false
                if (aiOn && myGen == gen) onBest(booked)
            }
            return
        }
        updateStatus("ИИ думает…")
        val snap = engine.snapshot()
        val myGen = gen
        Thread {
            val best = try { snap.bestMove(budget) } catch (e: Exception) { null }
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
        historyKeys.add(posKey())
        engine.make(best)
        historyMoves.add(best)
        if (checkEnd()) return
        val notation = "${engine.sqName(best.from)} → ${engine.sqName(best.to)}"
        val acc = ScreenControlService.instance
        if (acc == null) {
            setStatusSafe("Тапы выключены (шаг ③). Сходи сам: $notation")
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
        games++
        val botWon = engine.inCheck(engine.whiteToMove) && engine.whiteToMove != botWhite
        if (botWon) saveBook()
        getSharedPreferences(XP_PREFS, Context.MODE_PRIVATE).edit().putInt("games", games).apply()
        val result = if (engine.inCheck(engine.whiteToMove)) {
            if (engine.whiteToMove) "☠ Мат — победили чёрные" else "☠ Мат — победили белые"
        } else "🤝 Пат — ничья"
        updateStatus("$result. Опыт: $games партий. Жми ↺ для новой")
        return true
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
        removeWindows()
        exitCalibration()
        capture.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "chessbot_channel"
        private const val NOTIF_ID = 45
        private const val CALIB_PREFS = "chessbot_calibration"
        private const val XP_PREFS = "chessbot_xp"
    }
}
