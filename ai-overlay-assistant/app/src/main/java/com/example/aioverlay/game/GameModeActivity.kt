package com.example.aioverlay.game

import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.aioverlay.CaptureResultHolder
import com.example.aioverlay.R
import com.example.aioverlay.ai.OpenRouterClient
import com.example.aioverlay.settings.SettingsRepository
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GameModeActivity : AppCompatActivity() {

    private lateinit var trainerStatus: TextView
    private lateinit var analysisCard: MaterialCardView
    private lateinit var analysisResult: TextView
    private lateinit var settings: SettingsRepository
    private var analyzing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_game)
        settings = SettingsRepository(this)
        trainerStatus = findViewById(R.id.trainerStatus)
        analysisCard = findViewById(R.id.analysisCard)
        analysisResult = findViewById(R.id.analysisResult)

        try {
            val v = packageManager.getPackageInfo(packageName, 0).versionName
            findViewById<TextView>(R.id.gameSubtitle).text =
                "Mobile Legends: Bang Bang — ассистент · v$v"
        } catch (e: Exception) { }

        findViewById<MaterialButton>(R.id.btnAssistant).setOnClickListener { launchAssistant() }
        findViewById<MaterialButton>(R.id.btnPickVideo).setOnClickListener { pickVideo() }
    }

    private fun launchAssistant() {
        if (settings.apiKey.isBlank()) {
            toast("Сначала добавьте API-ключ в приложении (шаг 3)")
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            toast("Дайте разрешение «поверх окон» (шаг 1)")
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        toast("Подтвердите запись экрана — без неё ассистент не видит игру")
        startActivityForResult(
            (getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager)
                .createScreenCaptureIntent(),
            REQ_CAPTURE
        )
    }

    private fun pickVideo() {
        if (settings.apiKey.isBlank()) {
            toast("Сначала добавьте API-ключ в приложении (шаг 3)")
            return
        }
        if (analyzing) {
            toast("Идёт разбор — подождите")
            return
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }
        startActivityForResult(
            Intent.createChooser(intent, "Выберите запись матча"),
            REQ_VIDEO
        )
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_CAPTURE -> {
                if (resultCode == RESULT_OK && data != null) {
                    CaptureResultHolder.save(resultCode, data)
                    startForegroundService(
                        Intent(this, GameAssistantService::class.java)
                    )
                    toast("Оверлей запущен ✓ — сворачивайте и заходите в игру")
                } else {
                    toast("Без записи экрана ассистент не видит игру")
                }
            }
            REQ_VIDEO -> {
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null) analyzeVideo(uri)
            }
        }
    }

    private fun analyzeVideo(uri: Uri) {
        analyzing = true
        analysisCard.visibility = View.GONE
        trainerStatus.visibility = View.VISIBLE
        trainerStatus.text = "Читаю видео и делаю кадры…"

        lifecycleScope.launch {
            val frames = withContext(Dispatchers.IO) { extractFrames(uri) }
            if (frames.isEmpty()) {
                trainerStatus.text = "✗ Не удалось прочитать видео — выберите другой файл"
                analyzing = false
                return@launch
            }
            trainerStatus.text = "ИИ смотрит матч (${frames.size} кадров)…"
            val client = OpenRouterClient(settings)
            val answer = withContext(Dispatchers.IO) {
                client.visionQuery(TRAINER_PROMPT, frames)
            }
            analyzing = false
            if (answer == null) {
                trainerStatus.text = "✗ ${client.lastError ?: "сервер не ответил"}"
                return@launch
            }
            trainerStatus.visibility = View.GONE
            analysisResult.text = answer
            analysisCard.visibility = View.VISIBLE
        }
    }

    private fun extractFrames(uri: Uri, count: Int = 8): List<Bitmap> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            val durationMs = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: 0L
            if (durationMs <= 0) return emptyList()
            val frames = mutableListOf<Bitmap>()
            for (i in 1..count) {
                val fraction = i.toDouble() / (count + 1)
                val timeUs = (durationMs * 1000 * fraction).toLong()
                val frame = retriever.getFrameAtTime(
                    timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                ) ?: continue
                val scaled = if (frame.width > 640) {
                    val ratio = 640f / frame.width
                    Bitmap.createScaledBitmap(
                        frame, 640, (frame.height * ratio).toInt().coerceAtLeast(1), true
                    )
                } else frame
                frames.add(scaled)
            }
            frames
        } catch (e: Exception) {
            emptyList()
        } finally {
            try { retriever.release() } catch (e: Exception) { }
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    companion object {
        private const val REQ_CAPTURE = 43
        private const val REQ_VIDEO = 77

        private const val TRAINER_PROMPT =
            "Ты профессиональный тренер по Mobile Legends: Bang Bang. " +
                "Ниже кадры из записи моего матча (по порядку). Проанализируй игру: " +
                "1) что происходило; " +
                "2) какие ошибки видны (позиционирование, тайминги, расход скиллов, решения); " +
                "3) пять конкретных советов, что делать иначе, чтобы играть сильнее. " +
                "Отвечай по-русски, структурированно и кратко."
    }
}
