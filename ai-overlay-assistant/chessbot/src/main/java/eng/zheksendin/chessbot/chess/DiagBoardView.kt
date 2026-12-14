package eng.zheksendin.chessbot.chess

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/**
 * Живая диагностическая мини-доска: показывает, что бот прочитал
 * с каждой клетки (белая/чёрная/пустая). Серая — доска ещё не прочитана.
 */
class DiagBoardView(context: Context) : View(context) {

    var occGetter: (() -> IntArray?)? = null

    private val paint = Paint()
    private val border = Paint().apply {
        color = 0xFF2979FF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val occ = occGetter?.invoke()
        val s = width / 8f
        for (r in 0..7) {
            for (f in 0..7) {
                val v = occ?.get(r * 8 + f)
                paint.color = when {
                    occ == null -> 0xFF3A4150.toInt()
                    v == 1 -> 0xFFF2F2F2.toInt()
                    v == -1 -> 0xFF14181F.toInt()
                    else -> if ((r + f) % 2 == 0) 0xFF9CB07A.toInt() else 0xFF66794C.toInt()
                }
                canvas.drawRect(f * s, r * s, (f + 1) * s, (r + 1) * s, paint)
            }
        }
        for (i in 0..8) {
            canvas.drawLine(0f, i * s, width.toFloat(), i * s, border)
            canvas.drawLine(i * s, 0f, i * s, height.toFloat(), border)
        }
    }

    fun refresh() {
        try {
            invalidate()
        } catch (e: Exception) { }
    }
}
