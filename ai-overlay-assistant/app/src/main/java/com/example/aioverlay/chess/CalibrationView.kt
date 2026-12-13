package com.example.aioverlay.chess

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/** Полноэкранная калибровка: два перетаскиваемых уголка + сетка 8x8. */
class CalibrationView(context: Context) : View(context) {

    var leftF = 0.06f
    var topF = 0.28f
    var rightF = 0.94f
    var bottomF = 0.96f

    var onDone: (() -> Unit)? = null

    private val linePaint = Paint().apply {
        color = Color.parseColor("#66FFEB3B")
        strokeWidth = 2f
    }
    private val handlePaint = Paint().apply {
        color = Color.parseColor("#E62979FF")
    }
    private val handleRing = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 40f
        setShadowLayer(6f, 2f, 2f, 0xCC000000.toInt())
    }
    private val scrimPaint = Paint().apply { color = Color.parseColor("#33000000") }

    private var dragLeft = false
    private var dragRight = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                val (lx, ly) = handlePos(true)
                val (rx, ry) = handlePos(false)
                val dl = abs(event.x - lx) < 90 && abs(event.y - ly) < 90
                val dr = abs(event.x - rx) < 90 && abs(event.y - ry) < 90
                if (dl || dr) {
                    dragLeft = dl
                    dragRight = dr && !dl
                    return true
                }
                dragLeft = false
                dragRight = false
            }
            MotionEvent.ACTION_MOVE -> {
                val w = width.toFloat()
                val h = height.toFloat()
                val x = event.x.coerceIn(0f, w)
                val y = event.y.coerceIn(0f, h)
                if (dragLeft) {
                    leftF = (x / w).coerceIn(0f, rightF - 0.2f)
                    topF = (y / h).coerceIn(0f, bottomF - 0.2f)
                } else if (dragRight) {
                    rightF = (x / w).coerceIn(leftF + 0.2f, 1f)
                    bottomF = (y / h).coerceIn(topF + 0.2f, 1f)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                dragLeft = false
                dragRight = false
                return true
            }
        }
        return true
    }

    private fun handlePos(isLeft: Boolean): Pair<Float, Float> =
        if (isLeft) Pair(leftF * width, topF * height)
        else Pair(rightF * width, bottomF * height)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), 120f, scrimPaint)
        canvas.drawText(
            "Растяни уголки точно по краям шахматной доски",
            24f, 60f, textPaint
        )
        canvas.drawText(
            "Жёлтая сетка должна совпасть с 64 клетками. Затем жми «Готово» внизу.",
            24f, 105f, textPaint
        )

        val l = leftF * width
        val t = topF * height
        val r = rightF * width
        val b = bottomF * height
        for (i in 0..8) {
            val x = l + (r - l) * i / 8f
            canvas.drawLine(x, t, x, b, linePaint)
        }
        for (i in 0..8) {
            val y = t + (b - t) * i / 8f
            canvas.drawLine(l, y, r, y, linePaint)
        }

        val (lx, ly) = handlePos(true)
        val (rx, ry) = handlePos(false)
        canvas.drawCircle(lx, ly, 28f, handlePaint)
        canvas.drawCircle(lx, ly, 28f, handleRing)
        canvas.drawCircle(rx, ry, 28f, handlePaint)
        canvas.drawCircle(rx, ry, 28f, handleRing)
    }
}
