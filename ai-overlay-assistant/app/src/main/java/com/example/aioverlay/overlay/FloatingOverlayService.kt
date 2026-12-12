package com.example.aioverlay.overlay

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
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
    private lateinit var panel: LinearLayout
    private lateinit var chatLog: LinearLayout
    private lateinit var input: EditText
    private lateinit var status: TextView
    private var session: AgentSession? = null
    private var voice: VoiceInput? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepository(this)
        capture = ScreenCaptureManager(this)
        if (com.example.aioverlay.CaptureResultHolder.isReady) {
            capture.start(
                com.example.aioverlay.CaptureResultHolder.resultCode,
                com.example.aioverlay.CaptureResultHolder.data!!
            )
        }
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        showBubble()
        togglePanel()
        addBubble("Система", greetingText())
    }

    private fun greetingText(): String {
        val screenControl = com.example.aioverlay.screen.ScreenControlService.instance != null ||
            com.example.aioverlay.screen.ShizukuControl.available()
        return buildString {
            append("✓ Ассистент запущен\n")
            append(
                if (screenControl) "Управление экраном: активно — могу тапать и свайпать"
                else "Режим: чат — отвечаю текстом (тапы недоступны)"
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
        if (::panel.isInitialized) {
            wm.removeView(panel)
            panel = LinearLayout(this)
            return
        }
        panel = LayoutInflater.from(this).inflate(R.layout.overlay_chat, null) as LinearLayout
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
            onAssistantText = { addBubble("ИИ", it) },
            onError = { addBubble("Ошибка", it) },
            onThinking = { thinking -> status.text = if (thinking) "Думаю…" else "" }
        ).also { session = it }
    }

    private fun addBubble(author: String, text: String) {
        if (!::chatLog.isInitialized) return
        val view = TextView(this).apply {
            this.text = "$author: $text"
            setPadding(12, 12, 12, 12)
        }
        chatLog.addView(view)
        panel.post { panel.invalidate() }
    }

    override fun onDestroy() {
        voice?.destroy()
        if (::bubble.isInitialized) wm.removeView(bubble)
        if (::panel.isInitialized && panel.parent != null) wm.removeView(panel)
        capture.stop()
        super.onDestroy()
    }
}
