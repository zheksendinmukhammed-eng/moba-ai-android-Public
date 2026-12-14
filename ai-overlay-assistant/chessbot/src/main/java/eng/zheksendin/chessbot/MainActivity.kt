package eng.zheksendin.chessbot

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var statusOverlay: TextView
    private lateinit var statusCapture: TextView
    private lateinit var statusAcc: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dp = resources.displayMetrics.density

        fun bg(color: String) = GradientDrawable().apply {
            setColor(Color.parseColor(color))
            cornerRadius = 12 * dp
        }

        val root = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0D1117")) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * dp).toInt(), (28 * dp).toInt(), (20 * dp).toInt(), (28 * dp).toInt())
        }
        root.addView(box, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        box.addView(TextView(this).apply {
            text = "♛ Chess Bot"
            setTextColor(Color.WHITE)
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })
        box.addView(TextView(this).apply {
            text = "Офлайн. Без API. Играет за тебя\nв любых шахматах"
            setTextColor(Color.parseColor("#8A93A5"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, (6 * dp).toInt(), 0, (18 * dp).toInt())
        })

        statusOverlay = stepView(box, "① Поверх окон", dp)
        statusCapture = stepView(box, "② Запись экрана", dp)
        statusAcc = stepView(box, "③ Тапы (доступность)", dp)

        box.addView(button("Разрешить поверх окон", "#2979FF") {
            if (Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } else {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        })
        box.addView(button("Разрешить запись экрана", "#2979FF") {
            val m = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(m.createScreenCaptureIntent(), 77)
        })
        box.addView(button("Включить доступность", "#2979FF") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })

        val run = Button(this).apply {
            text = "▶ ОТКРЫТЬ ОКОШКО"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            background = bg("#2E7D32")
            setPadding(0, (14 * dp).toInt(), 0, (14 * dp).toInt())
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    statusOverlay.text = "① Поверх окон — ✗ сначала разреши"
                    return@setOnClickListener
                }
                startForegroundService(Intent(this@MainActivity, BotService::class.java))
                moveTaskToBack(true)
            }
        }
        box.addView(
            run,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = (16 * dp).toInt() }
        )

        box.addView(TextView(this).apply {
            text = "В окошке: «Сетка» — подгони 4 ползунка по 64 клеткам доски, «ИИ» — включи. Дальше он сам."
            setTextColor(Color.parseColor("#5A6478"))
            textSize = 12f
            setPadding(0, (16 * dp).toInt(), 0, 0)
        })

        setContentView(root)
    }

    private fun stepView(box: LinearLayout, label: String, dp: Float): TextView =
        TextView(this).apply {
            text = "$label — проверяю…"
            setTextColor(Color.parseColor("#DDE3EE"))
            textSize = 14f
            setPadding((4 * dp).toInt(), (4 * dp).toInt(), 0, (4 * dp).toInt())
            box.addView(this)
        }

    private fun button(text: String, color: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(color))
                cornerRadius = 10 * resources.displayMetrics.density
            }
            setOnClickListener { onClick() }
        }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        statusOverlay.text =
            if (Settings.canDrawOverlays(this)) "① Поверх окон — ✓" else "① Поверх окон — ✗ нужно разрешение"
        statusCapture.text =
            if (CaptureResultHolder.isReady) "② Запись экрана — ✓" else "② Запись экрана — ✗ нажми кнопку ниже"
        statusAcc.text =
            if (eng.zheksendin.chessbot.screen.ScreenControlService.instance != null) "③ Тапы — ✓"
            else "③ Тапы — ✗ включи «Chess Bot — тапы» в доступности"
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 77 && data != null) {
            CaptureResultHolder.save(resultCode, data)
            refreshStatus()
        }
    }
}
