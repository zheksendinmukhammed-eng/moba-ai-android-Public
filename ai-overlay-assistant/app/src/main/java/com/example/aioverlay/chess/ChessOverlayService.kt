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
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.example.aioverlay.MainActivity
import com.example.aioverlay.chess.ChessEngine.Companion.QUEEN

/** Плавающее шахматное «мод-меню»: доска + встроенный движок. Работает без интернета и без API. */
class ChessOverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var engine: ChessEngine
    private lateinit var boardView: ChessBoardView
    private lateinit var status: TextView
    private lateinit var btnBot: Button
    private var panelParams: WindowManager.LayoutParams? = null

    private var botSide = 0 // 0 выкл, 1 белые, -1 чёрные
    private var selected = -1
    private var thinking = false
    private var gameOver = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        engine = ChessEngine()
        engine.reset()
        try {
            showPanel()
            updateStatus("Ход белых. Тапни фигуру, затем клетку.")
            maybeBotMoves()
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

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnBot = Button(this).apply {
            text = botLabel()
            setTextColor(Color.WHITE)
            textSize = 12f
            background = buttonBackground("#1E242E")
            setOnClickListener {
                botSide = when (botSide) { 0 -> -1; -1 -> 1; else -> 0 }
                text = botLabel()
                gameOver = false
                updateStatus(currentStatus())
                maybeBotMoves()
            }
        }
        val btnHint = Button(this).apply {
            text = "Совет"
            setTextColor(Color.WHITE)
            textSize = 12f
            background = buttonBackground("#2979FF")
            setOnClickListener { showHint() }
        }
        row1.addView(btnBot, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        row1.addView(btnHint, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(
            row1,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4) }
        )

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnNew = Button(this).apply {
            text = "Новая игра"
            setTextColor(Color.WHITE)
            textSize = 12f
            background = buttonBackground("#1E242E")
            setOnClickListener { newGame() }
        }
        val btnFlip = Button(this).apply {
            text = "⟳ Повернуть"
            setTextColor(Color.WHITE)
            textSize = 12f
            background = buttonBackground("#1E242E")
            setOnClickListener {
                boardView.flipped = !boardView.flipped
                boardView.invalidate()
            }
        }
        row2.addView(btnNew, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        row2.addView(btnFlip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(
            row2,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4) }
        )

        panelParams = WindowManager.LayoutParams(
            dp(316),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(60)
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

    private fun botLabel(): String = when (botSide) {
        0 -> "Бот: ВЫКЛ"
        1 -> "Бот: за белых"
        else -> "Бот: за чёрных"
    }

    private fun onSquareTap(sq: Int) {
        if (thinking || gameOver) return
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
        if (gameOver || botSide == 0 || thinking) return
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
            android.os.Handler(mainLooper).post {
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
        if (thinking || gameOver) return
        thinking = true
        updateStatus("Ищу лучший ход…")
        val snap = engine.snapshot()
        Thread {
            val move = try { snap.bestMove(900) } catch (e: Exception) { null }
            android.os.Handler(mainLooper).post {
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
        selected = -1
        boardView.lastFrom = -1
        boardView.lastTo = -1
        boardView.hintFrom = -1
        boardView.hintTo = -1
        boardView.selected = -1
        boardView.targets = emptySet()
        boardView.invalidate()
        updateStatus("Ход белых. Тапни фигуру, затем клетку.")
        maybeBotMoves()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (::boardView.isInitialized && boardView.parent != null) {
            wm.removeView(boardView.rootView)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "chess_channel"
        private const val NOTIF_ID = 44
    }
}
