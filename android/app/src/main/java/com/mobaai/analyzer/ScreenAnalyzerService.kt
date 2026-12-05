package com.mobaai.analyzer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import org.opencv.android.OpenCVLoader
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Сервис: захватывает экран (MediaProjection), распознаёт состояние игры
 * (OpenCV: HP-бары, миникарта) и отправляет его советнику в Termux
 * (127.0.0.1:8766). Никакой имитации касаний и ввода — только чтение.
 */
class ScreenAnalyzerService : Service() {

    companion object {
        const val CHANNEL_ID = "moba_ai_analyzer"
        const val ANALYSIS_INTERVAL_MS = 600L
        const val ADVISOR_PORT = 8766
        var pendingResultCode: Int = 0
        var pendingData: Intent? = null
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var detector: Detector? = null
    private var client: AdvisorClient? = null
    private var overlay: TextView? = null
    private val running = AtomicBoolean(false)
    private lateinit var workerThread: HandlerThread
    private lateinit var worker: Handler

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!OpenCVLoader.initDebug()) {
            stopSelf()
            return
        }
        startForegroundNotification()
        detector = Detector()
        client = AdvisorClient(ADVISOR_PORT)
        workerThread = HandlerThread("MobaAiAnalysis")
        workerThread.start()
        worker = Handler(workerThread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val data = pendingData ?: return START_NOT_STICKY
        if (running.get()) return START_STICKY
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(pendingResultCode, data)
        if (projection == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        running.set(true)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, worker)
        setupDisplay()
        setupOverlay()
        scheduleAnalysis()
        return START_STICKY
    }

    private fun setupDisplay() {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        val width = metrics.widthPixels / 2
        val height = metrics.heightPixels / 2
        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        virtualDisplay = projection?.createVirtualDisplay(
            "MobaAiCapture", width, height, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, worker
        )
    }

    private fun scheduleAnalysis() {
        if (!running.get()) return
        worker.postDelayed({
            try {
                analyzeFrame()
            } catch (_: Exception) {
            }
            scheduleAnalysis()
        }, ANALYSIS_INTERVAL_MS)
    }

    private fun analyzeFrame() {
        val reader = imageReader ?: return
        val image: Image = reader.acquireLatestImage() ?: return
        val state = try {
            detector?.analyze(image)
        } finally {
            image.close()
        }
        state ?: return
        val response = try {
            client?.ask(stateToJson(state))
        } catch (_: Exception) {
            null
        }
        val hintText = response?.optString("hint", "") ?: ""
        if (hintText.isNotEmpty()) {
            showHint(hintText, response?.optInt("severity", 0) ?: 0)
        }
    }

    private fun stateToJson(state: ScreenState): JSONObject {
        val obj = JSONObject()
        obj.put("self_hp", state.selfHpPct)
        obj.put("self_mana", state.selfManaPct)
        obj.put("enemy_heroes", state.enemyHeroes)
        obj.put("ally_heroes", state.allyHeroes)
        obj.put("enemies_on_minimap", JSONArray(state.enemiesOnMinimap.map {
            JSONObject().put("x", it.first).put("y", it.second)
        }))
        obj.put("allies_on_minimap", JSONArray(state.alliesOnMinimap.map {
            JSONObject().put("x", it.first).put("y", it.second)
        }))
        obj.put("tower_bars", state.towerBars)
        return obj
    }

    private fun setupOverlay() {
        if (!android.provider.Settings.canDrawOverlays(this)) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        params.y = 120
        val view = TextView(this)
        view.textSize = 18f
        view.setTextColor(0xFF22C55E.toInt())
        view.setBackgroundColor(0x990D1117.toInt())
        view.setPadding(24, 12, 24, 12)
        wm.addView(view, params)
        overlay = view
    }

    private fun showHint(text: String, severity: Int) {
        val view = overlay ?: return
        Handler(Looper.getMainLooper()).post {
            view.text = text
            view.setTextColor(
                when (severity) {
                    2 -> 0xFFEF4444.toInt()
                    1 -> 0xFFFBBF24.toInt()
                    else -> 0xFF22C55E.toInt()
                }
            )
        }
    }

    private fun startForegroundNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Анализ экрана MOBA AI", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification: Notification = if (Build.VERSION.SDK_INT >= 29) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("MOBA AI — анализатор")
                .setContentText("Идёт анализ экрана (только чтение).")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build()
        } else {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("MOBA AI — анализатор")
                .setContentText("Идёт анализ экрана (только чтение).")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build()
        }
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notification)
        }
    }

    override fun onDestroy() {
        running.set(false)
        overlay?.let {
            try {
                (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it)
            } catch (_: Exception) {
            }
        }
        overlay = null
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
        client?.close()
        workerThread.quitSafely()
        super.onDestroy()
    }
}
