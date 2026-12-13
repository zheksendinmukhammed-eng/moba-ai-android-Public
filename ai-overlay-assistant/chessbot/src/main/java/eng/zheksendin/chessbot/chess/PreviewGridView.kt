package eng.zheksendin.chessbot.chess

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/**
 * Прозрачная сетка поверх экрана для калибровки. Окно полностью сквозное
 * (FLAG_NOT_TOUCHABLE): не перехватывает ни одно касание — заблокировать
 * экран этим окном невозможно.
 */
class PreviewGridView(context: Context) : View(context) {

    var rectGetter: (() -> BoardReader.BoardRect?)? = null

    private val gridPaint = Paint().apply {
        color = Color.parseColor("#88FFEB3B")
        strokeWidth = 3f
    }
    private val borderPaint = Paint().apply {
        color = Color.parseColor("#FF2979FF")
        strokeWidth = 6f
        style = Paint.Style.STROKE
    }
    private val scrimPaint = Paint().apply { color = Color.parseColor("#59000000") }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val rect = rectGetter?.invoke() ?: return
        val l = rect.leftF * width
        val t = rect.topF * height
        val r = rect.rightF * width
        val b = rect.bottomF * height
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)
        canvas.drawRect(0f, 0f, width.toFloat(), t, scrimPaint)
        canvas.drawRect(0f, b, width.toFloat(), height.toFloat(), scrimPaint)
        canvas.drawRect(0f, t, l, b, scrimPaint)
        canvas.drawRect(r, t, width.toFloat(), b, scrimPaint)
        for (i in 0..8) {
            val x = l + (r - l) * i / 8f
            canvas.drawLine(x, t, x, b, gridPaint)
        }
        for (i in 0..8) {
            val y = t + (b - t) * i / 8f
            canvas.drawLine(l, y, r, y, gridPaint)
        }
        canvas.drawRect(l, t, r, b, borderPaint)
    }
}
