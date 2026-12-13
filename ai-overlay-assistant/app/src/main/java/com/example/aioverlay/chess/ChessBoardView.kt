package com.example.aioverlay.chess

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

/** Мини-доска 8x8: рисует позицию, подсветки и обрабатывает тапы. */
class ChessBoardView(context: Context) : View(context) {

    var flipped = false
    var lastFrom = -1
    var lastTo = -1
    var selected = -1
    var targets: Set<Int> = emptySet()
    var hintFrom = -1
    var hintTo = -1

    var pieceAt: ((Int) -> Int)? = null
    var onSquareTap: ((Int) -> Unit)? = null

    private val lightPaint = Paint().apply { color = Color.parseColor("#EBECD0") }
    private val darkPaint = Paint().apply { color = Color.parseColor("#739552") }
    private val selPaint = Paint().apply { color = Color.parseColor("#907E9BFF") }
    private val lastPaint = Paint().apply { color = Color.parseColor("#66F6F669") }
    private val hintPaint = Paint().apply { color = Color.parseColor("#90FF9800") }
    private val dotPaint = Paint().apply { color = Color.parseColor("#55000000") }
    private val piecePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        setShadowLayer(3f, 1f, 1f, 0x99000000)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val get = pieceAt ?: return
        val s = width / 8f
        for (vr in 0..7) {
            for (vf in 0..7) {
                val sq = if (flipped) (7 - vr) * 8 + (7 - vf) else vr * 8 + vf
                val left = vf * s
                val top = vr * s
                canvas.drawRect(left, top, left + s, top + s,
                    if ((vr + vf) % 2 == 0) lightPaint else darkPaint)
                if (sq == lastFrom || sq == lastTo) canvas.drawRect(left, top, left + s, top + s, lastPaint)
                if (sq == hintFrom || sq == hintTo) canvas.drawRect(left, top, left + s, top + s, hintPaint)
                if (sq == selected) canvas.drawRect(left, top, left + s, top + s, selPaint)
                if (sq in targets) {
                    canvas.drawCircle(left + s / 2, top + s / 2, s * 0.14f, dotPaint)
                }
                val p = get(sq)
                if (p != 0) {
                    piecePaint.textSize = s * 0.78f
                    piecePaint.color = if (p > 0) Color.WHITE else Color.parseColor("#1A1A1A")
                    val glyph = glyphFor(p)
                    val fm = piecePaint.fontMetrics
                    val baseline = top + s / 2 - (fm.ascent + fm.descent) / 2
                    canvas.drawText(glyph, left + s / 2, baseline, piecePaint)
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            val s = width / 8f
            val vf = (event.x / s).toInt()
            val vr = (event.y / s).toInt()
            if (vf in 0..7 && vr in 0..7) {
                val sq = if (flipped) (7 - vr) * 8 + (7 - vf) else vr * 8 + vf
                onSquareTap?.invoke(sq)
                return true
            }
        }
        return true
    }

    private fun glyphFor(p: Int): String = when (kotlin.math.abs(p)) {
        ChessEngine.KING -> "♚"
        ChessEngine.QUEEN -> "♛"
        ChessEngine.ROOK -> "♜"
        ChessEngine.BISHOP -> "♝"
        ChessEngine.KNIGHT -> "♞"
        else -> "♟"
    }
}
