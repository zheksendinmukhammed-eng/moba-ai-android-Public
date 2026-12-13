package eng.zheksendin.chessbot.chess

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

/**
 * Сенсорная калибровочная сетка на весь экран.
 * Тянешь палец по сетке — она плавно двигается целиком.
 * Тянешь у края (или угла) — этот край тянется за пальцем.
 * Окно перехватывает касания только пока калибровка открыта;
 * кнопки «Доска настроена»/«Отмена» живут в панели поверх.
 */
class PreviewGridView(context: Context) : View(context) {

    var rectGetter: (() -> BoardReader.BoardRect?)? = null
    var onRectChanged: ((l: Float, t: Float, r: Float, b: Float) -> Unit)? = null

    private var mode = 0
    private var downRawX = 0f
    private var downRawY = 0f
    private var grabL = 0f
    private var grabT = 0f
    private var grabR = 0f
    private var grabB = 0f

    private val gridPaint = Paint().apply {
        color = Color.parseColor("#88FFEB3B")
        strokeWidth = 3f
    }
    private val borderPaint = Paint().apply {
        color = Color.parseColor("#FF2979FF")
        strokeWidth = 6f
        style = Paint.Style.STROKE
    }
    private val edgePaint = Paint().apply {
        color = Color.parseColor("#552979FF")
        style = Paint.Style.FILL
    }
    private val scrimPaint = Paint().apply { color = Color.parseColor("#40000000") }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val rect = rectGetter?.invoke() ?: return false
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return false
        val nx = event.rawX / w
        val ny = event.rawY / h
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                grabL = rect.leftF
                grabT = rect.topF
                grabR = rect.rightF
                grabB = rect.bottomF
                mode = 0
                val band = 0.08f
                if (Math.abs(nx - rect.leftF) < band) mode = mode or 1
                if (Math.abs(ny - rect.topF) < band) mode = mode or 2
                if (Math.abs(nx - rect.rightF) < band) mode = mode or 4
                if (Math.abs(ny - rect.bottomF) < band) mode = mode or 8
                if (mode == 0 && nx > rect.leftF && nx < rect.rightF &&
                    ny > rect.topF && ny < rect.bottomF
                ) mode = 16
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                var l = rect.leftF
                var t = rect.topF
                var r = rect.rightF
                var b = rect.bottomF
                if (mode == 16) {
                    val dx = (event.rawX - downRawX) / w
                    val dy = (event.rawY - downRawY) / h
                    l = (grabL + dx).coerceIn(0f, 1f - (grabR - grabL))
                    r = l + (grabR - grabL)
                    t = (grabT + dy).coerceIn(0f, 1f - (grabB - grabT))
                    b = t + (grabB - grabT)
                } else if (mode != 0) {
                    if (mode and 1 != 0) l = nx.coerceIn(0f, r - 0.2f)
                    if (mode and 4 != 0) r = nx.coerceIn(l + 0.2f, 1f)
                    if (mode and 2 != 0) t = ny.coerceIn(0f, b - 0.2f)
                    if (mode and 8 != 0) b = ny.coerceIn(t + 0.2f, 1f)
                } else {
                    return true
                }
                onRectChanged?.invoke(l, t, r, b)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mode = 0
                return true
            }
            else -> return false
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val rect = rectGetter?.invoke() ?: return
        val l = rect.leftF * width
        val t = rect.topF * height
        val r = rect.rightF * width
        val b = rect.bottomF * height
        val edge = width / 24f
        canvas.drawRect(l - edge, t - edge, r + edge, t, edgePaint)
        canvas.drawRect(l - edge, b, r + edge, b + edge, edgePaint)
        canvas.drawRect(l - edge, t, l, b, edgePaint)
        canvas.drawRect(r, t, r + edge, b, edgePaint)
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
