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
import eng.zheksendin.chessbot.screen.ScreenCaptureManager
import eng.zheksendin.chessbot.screen.ScreenControlService

/**
 * Мини-окно шахматного бота без ручной калибровки: бот сам находит доску
 * на скриншоте (по двум цветам клеток и квадратной форме), сам определяет
 * ориентацию, сам замечает ход соперника и сам тапает ответ.
 * Офлайн, без API.
 */
class BotService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var engine: ChessEngine
    private lateinit var status: TextView
    private lateinit var diagView: DiagBoardView
    private lateinit var readCounter: TextView
    private lateinit var btnAi: Button
    private var lastRead: IntArray? = null
    private var panelParams: WindowManager.LayoutParams? = null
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
    private var failStreak = 0
    private var flipped = false
    private var boardRect: BoardReader.BoardRect? = null

    private var games = 0
    private val historyKeys = ArrayList<String>()
    private val historyMoves = ArrayList<ChessEngine.Move>()
    private val bookMem = HashMap<String, IntArray>()

    private val handler = Handler(Looper.getMainLooper())
    private val watcher = Runnable { tick() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        engine = ChessEngine()
        engine.reset()
        games = getSharedPreferences(XP_PREFS, Context.MODE_PRIVATE).getInt("games", 0)
        loadBook()
        try {
            showPanel()
            updateStatus("Включи ИИ — доску найду сам")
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
            textSize = 15f
            setPadding(dp(10), dp(2), dp(10), dp(2))
            setOnClickListener { resetGame() }
        }
        val close = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#E57373"))
            textSize = 15f
            setPadding(dp(4), dp(2), dp(6), dp(2))
            setOnClickListener { minimizeToBubble() }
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

        btnAi = makeButton("ИИ: ВЫКЛ", "#1E242E") { toggleAi() }
        root.addView(
            btnAi,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(6) }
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

    // ---------- Сворачивание в пузырь ----------

    @SuppressLint("ClickableViewAccessibility")
    private fun minimizeToBubble() {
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

    // ---------- ИИ ----------

    private fun toggleAi() {
        aiOn = !aiOn
        gen++
        btnAi.text = if (aiOn) "ИИ: ВКЛ ✓" else "ИИ: ВЫКЛ"
        btnAi.background = buttonBackground(if (aiOn) "#2E7D32" else "#1E242E")
        if (aiOn) {
            if (!captureStarted && CaptureResultHolder.isReady) ensureCapture()
            startTicks = 0
            awaitingScreen = false
            failStreak = 0
            updateStatus("ИИ включён. Ищу доску и жду партию…")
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
        failStreak = 0
        historyKeys.clear()
        historyMoves.clear()
        updateStatus(if (aiOn) "Сброшено. Жду начальную расстановку…" else "Сброшено")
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

    private fun tick() {
        if (!aiOn) return
        handler.postDelayed(watcher, 2000)
        if (busy || botThinking) return
        if (!CaptureResultHolder.isReady) {
            updateStatus("✗ Нет записи экрана — шаг ② в приложении")
            return
        }
        ensureCapture()
        if (!captureStarted) return
        busy = true
        val myGen = gen
        Thread {
            val bmp = try { capture.capture() } catch (e: Exception) { null }
            var rect = boardRect
            var occ: IntArray? = null
            if (bmp != null && rect != null) {
                occ = try { BoardReader.readOccupancy(bmp, rect) } catch (e: Exception) { null }
            }
            var needDetect = bmp == null || occ == null
            if (!needDetect && !synced && occ != null) {
                if (matches(occ, engine.occupancy()) < 61) needDetect = true
            }
            if (needDetect && bmp != null) {
                val det = detectRect(bmp)
                if (det != null) {
                    var probe = try { BoardReader.readOccupancy(bmp, det) } catch (e: Exception) { null }
                    if (probe != null && !synced) {
                        val m1 = matches(probe, engine.occupancy())
                        val m2 = matches(flipArr(probe), engine.occupancy())
                        if (m2 > m1) flipped = true else if (m1 >= 61) flipped = false
                    }
                    rect = det.copy(flipped = flipped)
                    boardRect = rect
                    occ = try { BoardReader.readOccupancy(bmp, rect!!) } catch (e: Exception) { null }
                }
            }
            handler.post {
                busy = false
                lastRead = occ
                try { diagView.refresh() } catch (e: Exception) { }
                if (occ != null) {
                    val cur = engine.occupancy()
                    try { readCounter.text = "Доска: ${matches(occ, cur)}/64" } catch (e: Exception) { }
                } else {
                    try { readCounter.text = "Доска: ищу…" } catch (e: Exception) { }
                    boardRect = null
                }
                if (aiOn && myGen == gen) onScreen(occ)
            }
        }.start()
    }

    private fun matches(occ: IntArray, ref: IntArray): Int {
        var m = 0
        for (i in 0 until 64) if (occ[i] == ref[i]) m++
        return m
    }

    private fun flipArr(occ: IntArray): IntArray {
        val out = IntArray(64)
        for (sq in 0 until 64) out[(7 - sq / 8) * 8 + (7 - sq % 8)] = occ[sq]
        return out
    }

    private fun onScreen(occ: IntArray?) {
        if (occ == null) {
            updateStatus("Ищу доску на экране…")
            return
        }
        if (!synced) {
            val startOcc = engine.occupancy()
            val m = matches(occ, startOcc)
            if (m >= 61) {
                startTicks++
                if (startTicks >= 2) {
                    synced = true
                    botWhite = true
                    updateStatus("Начало партии ✓. Играю белыми…")
                    botMove()
                } else {
                    updateStatus("Начальная расстановка ($m/64). Стартую…")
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
                    updateStatus("Жду партию: открой доску с начальной расстановкой")
                }
            }
            return
        }
        if (occ.contentEquals(engine.occupancy())) {
            failStreak = 0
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
            failStreak++
            if (failStreak >= 3) {
                failStreak = 0
                boardRect = null
                updateStatus("Доска съехала — ищу заново…")
            } else {
                updateStatus("Ход не распознан, пробую снова…")
            }
            return
        }
        failStreak = 0
        historyKeys.add(posKey())
        engine.make(move)
        historyMoves.add(move)
        updateStatus("Соперник: ${engine.sqName(move.from)}→${engine.sqName(move.to)}. Думаю…")
        botMove()
    }

    /**
     * Автопоиск доски на скриншоте: два самых частых цвета (светлые и тёмные
     * клетки) + самый большой квадратный блоб этого узора.
     */
    private fun detectRect(bmp: android.graphics.Bitmap): BoardReader.BoardRect? {
        return try {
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
            if (bin2 < 0 || Math.abs(c1 - c2) < 24f || n2 < lum.size / 20) return null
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
            if (!squareOk || !bigOk || !fillOk) return null
            val leftF = (minx / sw.toFloat()).coerceIn(0f, 1f)
            val rightF = ((maxx + 1) / sw.toFloat()).coerceIn(leftF + 0.2f, 1f)
            val topF = (miny / sh.toFloat()).coerceIn(0f, 1f)
            val bottomF = ((maxy + 1) / sh.toFloat()).coerceIn(topF + 0.2f, 1f)
            BoardReader.BoardRect(leftF, topF, rightF, bottomF, flipped)
        } catch (e: Exception) {
            android.util.Log.e("ChessBot", "detect failed", e)
            null
        }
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
        capture.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "chessbot_channel"
        private const val NOTIF_ID = 45
        private const val XP_PREFS = "chessbot_xp"
    }
}
