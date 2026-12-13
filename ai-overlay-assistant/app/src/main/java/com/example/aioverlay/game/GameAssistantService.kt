package com.example.aioverlay.game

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
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.aioverlay.CaptureResultHolder
import com.example.aioverlay.MainActivity
import com.example.aioverlay.ai.OpenRouterClient
import com.example.aioverlay.screen.ScreenCaptureManager
import com.example.aioverlay.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class GameAssistantService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var settings: SettingsRepository
    private lateinit var capture: ScreenCaptureManager
    private lateinit var client: OpenRouterClient
    private lateinit var root: LinearLayout
    private lateinit var output: TextView
    private lateinit var btnLive: Button
    private var panelParams: WindowManager.LayoutParams? = null
    private var liveJob: Job? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var captureStarted = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        settings = SettingsRepository(this)
        capture = ScreenCaptureManager(this)
        client = OpenRouterClient(settings)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        try {
            tts = TextToSpeech(this) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = try {
                        tts?.language = Locale("ru")
                        true
                    } catch (e: Exception) {
                        false
                    }
                }
            }
        } catch (e: Exception) {
            ttsReady = false
        }
        try {
            showPanel()
            setOutput("✓ Ассистент игры запущен\n«Совет» — разбор драфта по скриншоту\n«Live» — голосовые подсказки каждые ~25 секунд")
        } catch (e: Exception) {
            android.util.Log.e("GameAssistant", "overlay init failed", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        if (CaptureResultHolder.isReady && !captureStarted) {
            captureStarted = true
            try {
                capture.start(CaptureResultHolder.resultCode, CaptureResultHolder.data!!)
            } catch (e: Exception) {
                android.util.Log.e("GameAssistant", "capture start failed", e)
                setOutput("✗ Не удалось начать запись экрана — заново дайте разрешение в приложении")
            }
        }
        return START_NOT_STICKY
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Игровой ассистент", NotificationManager.IMPORTANCE_LOW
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
            .setSmallIcon(android.R.drawable.ic_menu_myplaces)
            .setContentTitle("Игровой ассистент активен")
            .setContentText("Советы по драфту и live-подсказки поверх игры")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showPanel() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panelBackground()
            setPadding(dp(14), dp(10), dp(14), dp(12))
        }

        val title = TextView(this).apply {
            text = "🎮 MLBB Ассистент"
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

        val btnDraft = Button(this).apply {
            text = "Совет (драфт)"
            setTextColor(Color.WHITE)
            textSize = 13f
            background = buttonBackground("#2979FF")
            setOnClickListener { draftAdvice() }
        }
        btnLive = Button(this).apply {
            text = "Live: ВЫКЛ"
            setTextColor(Color.WHITE)
            textSize = 13f
            background = buttonBackground("#1E242E")
            setOnClickListener { toggleLive() }
        }
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(btnDraft, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            })
            addView(btnLive, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(
            btnRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )

        output = TextView(this).apply {
            setTextColor(Color.parseColor("#DDE3EE"))
            textSize = 13f
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#10141B"))
                cornerRadius = dp(10).toFloat()
            }
            maxLines = 12
        }
        val outputScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = true }
        outputScroll.addView(
            output,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(
            outputScroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(180)
            ).apply { topMargin = dp(8) }
        )

        panelParams = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP }

        wm.addView(root, panelParams)

        var downX = 0f
        var downY = 0f
        var moved = false
        titleRow.setOnTouchListener { _, event ->
            val params = panelParams ?: return@setOnTouchListener true
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    if (Math.abs(event.rawX - downX) > 8 || Math.abs(event.rawY - downY) > 8) {
                        moved = true
                        params.x += (event.rawX - downX).toInt()
                        params.y += (event.rawY - downY).toInt()
                        downX = event.rawX; downY = event.rawY
                        wm.updateViewLayout(root, params)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun panelBackground(): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor("#E8161B22"))
        cornerRadius = dp(18).toFloat()
    }

    private fun buttonBackground(color: String): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(12).toFloat()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun setOutput(text: String) {
        try {
            if (::output.isInitialized) output.text = text
        } catch (e: Exception) { }
    }

    private fun draftAdvice() {
        setOutput("Делаю скриншот и разбираю драфт…")
        scope.launch {
            val bmp = capture.capture()
            if (bmp == null) {
                setOutput("✗ Скриншот не удался — вернитесь в приложение и заново дайте запись экрана (шаг 2)")
                return@launch
            }
            val answer = withContext(Dispatchers.IO) {
                client.visionQuery(DRAFT_PROMPT, listOf(bmp))
            }
            setOutput(answer ?: "✗ ${client.lastError ?: "сервер не ответил"}")
        }
    }

    private fun toggleLive() {
        val job = liveJob
        if (job != null && job.isActive) {
            job.cancel()
            liveJob = null
            btnLive.text = "Live: ВЫКЛ"
            setOutput("Live-подсказки выключены")
            return
        }
        btnLive.text = "Live: ВКЛ"
        liveJob = scope.launch {
            while (isActive) {
                askLiveTip()
                delay(LIVE_INTERVAL_MS)
            }
        }
    }

    private suspend fun askLiveTip() {
        setOutput("Смотрю на игру…")
        val bmp = capture.capture()
        if (bmp == null) {
            setOutput("✗ Скриншот не удался — проверьте разрешение записи экрана")
            return
        }
        val answer = withContext(Dispatchers.IO) {
            client.visionQuery(LIVE_PROMPT, listOf(bmp))
        }
        if (answer == null) {
            setOutput("✗ ${client.lastError ?: "сервер не ответил"}")
            return
        }
        val tip = answer.trim()
        if (tip == "—" || tip.isEmpty()) return
        setOutput(tip)
        speak(tip)
    }

    private fun speak(text: String) {
        if (!ttsReady) return
        try {
            tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "live_tip")
        } catch (e: Exception) { }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        liveJob?.cancel()
        scope.cancel()
        try { tts?.stop(); tts?.shutdown() } catch (e: Exception) { }
        if (::root.isInitialized && root.parent != null) wm.removeView(root)
        capture.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "game_assistant_channel"
        private const val NOTIF_ID = 43
        private const val LIVE_INTERVAL_MS = 25_000L

        private const val DRAFT_PROMPT =
            "Это скриншот экрана выбора героев (драфт) в Mobile Legends: Bang Bang. " +
                "Кратко: каких героев видно у противника, кого стоит пикнуть нашей команде и почему, " +
                "кого стоит забанить. Отвечай по-русски, максимум 6 строк. " +
                "Если на скриншоте не драфт MLBB — одной строкой скажи, что на нём видно."

        private const val LIVE_PROMPT =
            "Ты голосовой тренер по Mobile Legends: Bang Bang и смотришь скриншот матча игрока. " +
                "Дай ОДИН короткий совет по ситуации (максимум 15 слов, по-русски), " +
                "без приветствий и вступлений — только сам совет. " +
                "Если на кадре не игровой процесс — ответь ровно одним символом: —"
    }
}
