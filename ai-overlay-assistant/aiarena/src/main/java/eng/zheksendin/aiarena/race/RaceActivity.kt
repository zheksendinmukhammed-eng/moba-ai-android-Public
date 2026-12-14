package eng.zheksendin.aiarena.race

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout

class RaceActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(18, 20, 26))
        }
        val view = RaceView(this)
        root.addView(view, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(12, 12, 12, 20)
            gravity = Gravity.CENTER
        }
        fun button(label: String, onClick: () -> Unit): Button {
            val b = Button(this)
            b.text = label
            b.textSize = 15f
            b.isAllCaps = false
            b.typeface = Typeface.DEFAULT_BOLD
            b.background = GradientDrawable().apply {
                cornerRadius = 22f
                setColor(Color.rgb(48, 52, 66))
            }
            b.setPadding(28, 16, 28, 16)
            b.setOnClickListener { onClick() }
            return b
        }
        bar.addView(button("Новое поколение") { view.skipGeneration() })
        bar.addView(button("Скорость x1") {
            view.speed = when (view.speed) {
                1f -> 2f; 2f -> 4f; else -> 1f
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(12, 0, 0, 0) })
        root.addView(bar)
        setContentView(root)
    }
}
