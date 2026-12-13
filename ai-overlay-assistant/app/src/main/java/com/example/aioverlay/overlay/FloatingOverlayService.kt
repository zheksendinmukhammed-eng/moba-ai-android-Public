package com.example.aioverlay.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.example.aioverlay.CaptureResultHolder
import com.example.aioverlay.MainActivity
import com.example.aioverlay.R
import com.example.aioverlay.ai.AgentSession
import com.example.aioverlay.screen.ScreenCaptureManager
import com.example.aioverlay.settings.SettingsRepository
import com.example.aioverlay.voice.VoiceInput

class FloatingOverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var settings: SettingsRepository
    private lateinit var capture: ScreenCaptureManager
    private lateinit var bubble: View
    private lateinit var panel: View
    private lateinit var chatLog: LinearLayout
    private lateinit var input: EditText
    private lateinit var status: TextView
    private var session: AgentSession? = null
    private var voice: VoiceInput? = null
    private var captureStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        settings = SettingsRepository(this)
        capture = ScreenCaptureManager(this)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        try {
            showBubble()
            togglePanel()
            addBubble("Система", greetingText())
        } catch (e: Exception) {
            android.util.Log.e("AiOverlay", "overlay init failed", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        if (CaptureResultHolder.isReady && !captureStarted) {
            captureStarted = true
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(NOTIF_ID, notification)
            }
            try {
                capture.start(CaptureResultHolder.resultCode, CaptureResultHolder.data!!)
            } catch (e: Exception) {
                android.util.Log.e("AiOverlay", "capture start failed", e)
            }
        } else {
            startForeground(NOTIF_ID, notification)
        }
        return START_STICKY
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Ассистент", NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
        }
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_help)
            .setContentTitle("AI Overlay активен")
            .setContentText("Плавающий ассистент работает поверх приложений")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    private fun greetingText(): String {
        val screenControl = com.example.aioverlay.screen.ScreenControlService.instance != null
        return buildString {
            append("✓ Ассистент запущен\n")
            append(
                if (screenControl) "Тапы и свайпы активны — могу управлять экраном"
                else "Режим: чат и действия (tap/swipe выключены)"
            )
        }
    }

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun showBubble() {
        bubble = LayoutInflater.from(this).inflate(R.layout.overlay_bubble, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 400
        }
        wm.addView(bubble, params)

        var downX = 0f
        var downY = 0f
        var moved = false
        bubble.findViewById<View>(R.id.bubbleButton).setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    if (Math.abs(event.rawX - downX) > 8 || Math.abs(event.rawY - downY) > 8) {
                        moved = true
                        params.x += (event.rawX - downX).toInt()
                        params.y += (event.rawY - downY).toInt()
                        downX = event.rawX; downY = event.rawY
                        wm.updateViewLayout(bubble, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved) togglePanel(); true }
                else -> false
            }
        }
    }

    @SuppressLint("InflateParams")
    private fun togglePanel() {
        if (::panel.isInitialized && panel.parent != null) {
            wm.removeView(panel)
            return
        }
        panel = LayoutInflater.from(this).inflate(R.layout.overlay_chat, null)
        chatLog = panel.findViewById(R.id.chatLog)
        input = panel.findViewById(R.id.chatInput)
        status = panel.findViewById(R.id.status)

        panel.findViewById<View>(R.id.btnClose).setOnClickListener { togglePanel() }
        panel.findViewById<View>(R.id.btnSend).setOnClickListener { sendText() }
        panel.findViewById<View>(R.id.btnMic).setOnClickListener { startVoice() }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM
        }
        wm.addView(panel, params)
    }

    private fun sendText() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        input.setText("")
        addBubble("Вы", text)
        ensureSession().sendUserText(text)
    }

    private fun startVoice() {
        if (voice == null) {
            voice = VoiceInput(
                this,
                onResult = {
                    status.text = ""
                    addBubble("Вы (голос)", it)
                    ensureSession().sendUserText(it)
                },
                onState = { status.text = it }
            )
        }
        voice?.startListening()
    }

    private fun ensureSession(): AgentSession {
        session?.let { return it }
        val executor = ScreenToolExecutor(this, capture) { }
        return AgentSession(
            settings,
            executor,
            com.example.aioverlay.ai.ExperienceStore(this),
            onAssistantText = { addBubble("ИИ", it) },
            onError = { addBubble("Ошибка", it) },
            onThinking = { thinking -> status.text = if (thinking) "Думаю…" else "" }
        ).also { session = it }
    }

    private fun addBubble(author: String, text: String) {
        try {
            if (!::chatLog.isInitialized || chatLog.parent == null) return
            val view = TextView(this).apply {
                this.text = "$author: $text"
                setPadding(12, 12, 12, 12)
            }
            chatLog.addView(view)
            panel.post { panel.invalidate() }
        } catch (e: Exception) {
            android.util.Log.e("AiOverlay", "addBubble failed", e)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        voice?.destroy()
        if (::bubble.isInitialized && bubble.parent != null) wm.removeView(bubble)
        if (::panel.isInitialized && panel.parent != null) wm.removeView(panel)
        capture.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "assistant_channel"
        private const val NOTIF_ID = 42
    }
}
