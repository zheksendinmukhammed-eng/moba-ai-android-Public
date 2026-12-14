package eng.zheksendin.aiarena

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import eng.zheksendin.aiarena.arena.ArenaActivity
import eng.zheksendin.aiarena.chess.ChessShowActivity
import eng.zheksendin.aiarena.race.RaceActivity

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(14, 16, 22))
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(40, 70, 40, 40)
        }

        val title = TextView(this).apply {
            text = "AI ARENA"
            textSize = 40f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "ИИ играет сам — а ты смотри, как он учится.\nНейросети живут в этом приложении, интернет не нужен."
            textSize = 16f
            setTextColor(Color.rgb(170, 176, 192))
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 46)
        }
        root.addView(title)
        root.addView(subtitle)

        fun card(label: String, desc: String, onClick: () -> Unit) {
            val btn = Button(this).apply {
                text = "$label\n$desc"
                textSize = 17f
                isAllCaps = false
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    cornerRadius = 26f
                    setColor(Color.rgb(40, 44, 58))
                    setStroke(2, Color.rgb(70, 76, 96))
                }
                setPadding(30, 26, 30, 26)
                setOnClickListener { onClick() }
            }
            root.addView(btn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 16, 0, 0) })
        }

        card("🏎 ГОНКИ-ЭВОЛЮЦИЯ", "24 нейромашины. Каждое поколение едут быстрее — смотрим рекорды") {
            startActivity(Intent(this, RaceActivity::class.java))
        }
        card("⚔️ АРЕНА НЕЙРО-БОЙЦОВ", "Две команды дерутся сами. Победители эволюционируют в следующем бою") {
            startActivity(Intent(this, ArenaActivity::class.java))
        }
        card("♟ ШАХМАТНОЕ ШОУ", "ИИ против ИИ бесконечный showmatch со счётом") {
            startActivity(Intent(this, ChessShowActivity::class.java))
        }

        setContentView(root)
    }
}
