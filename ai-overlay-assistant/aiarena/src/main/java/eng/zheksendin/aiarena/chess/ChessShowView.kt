package eng.zheksendin.aiarena.chess

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.HandlerThread
import android.view.View

/**
 * Шоу-матч: два ИИ (движок против самого себя с разной глубиной) играют друг против
 * друга бесконечно. Движок живёт в фоновом потоке, экран получает только копии позиции.
 */
class ChessShowView(context: Context) : View(context) {

    private var running = false
    private val botThread = HandlerThread("aiarena-bots")
    private lateinit var botHandler: Handler
    private val mainHandler = Handler(context.mainLooper)

    private val engine = ChessEngine()
    private val whiteBudget = 450L
    private val blackBudget = 450L

    @Volatile private var uiBoard = IntArray(64)
    @Volatile private var uiWhiteToMove = true
    @Volatile private var lastFrom = -1
    @Volatile private var lastTo = -1
    @Volatile private var moveNo = 0
    @Volatile private var thinking = false
    @Volatile private var statusText = ""
    @Volatile private var gameOverText = ""
    private var whiteWins = 0
    private var blackWins = 0
    private var draws = 0

    private val sqPaint = Paint()
    private val hlPaint = Paint().apply { color = Color.argb(90, 255, 220, 60) }
    private val piecePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.BLACK
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 36f
        isFakeBoldText = true
    }
    private val subPaint = Paint(textPaint).apply { textSize = 26f; color = Color.rgb(180, 186, 200) }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (running) return
        running = true
        botThread.start()
        botHandler = Handler(botThread.looper)
        startGame()
        botHandler.post(::playLoop)
    }

    override fun onDetachedFromWindow() {
        running = false
        if (::botHandler.isInitialized) botHandler.removeCallbacksAndMessages(null)
        if (botThread.isAlive) botThread.quitSafely()
        super.onDetachedFromWindow()
    }

    private fun startGame() {
        engine.reset()
        moveNo = 0
        lastFrom = -1; lastTo = -1
        gameOverText = ""
        statusText = "Новая партия"
    }

    private fun playLoop() {
        if (!running) return
        val moves = engine.legalMoves()
        val sideWhite = engine.whiteToMove
        if (moves.isEmpty() || moveNo >= 300) {
            gameOverText = when {
                moveNo >= 300 -> "Ничья: 300 ходов"
                engine.inCheck(sideWhite) -> if (sideWhite) {
                    blackWins++; "Мат! Победили чёрные"
                } else {
                    whiteWins++; "Мат! Победили белые"
                }
                else -> { draws++; "Ничья: пат" }
            }
            publish()
            botHandler.postDelayed({
                if (running) {
                    startGame()
                    playLoop()
                }
            }, 2200L)
            return
        }
        thinking = true
        statusText = if (sideWhite) "Ход $moveNo — думают белые…" else "Ход $moveNo — думают чёрные…"
        publish()
        val mv = engine.bestMove(if (sideWhite) whiteBudget else blackBudget)
        if (!running || mv == null) return
        engine.make(mv)
        moveNo++
        lastFrom = mv.from; lastTo = mv.to
        thinking = false
        publish()
        botHandler.post(::playLoop)
    }

    private fun publish() {
        val occ = engine.occupancy()
        val wtm = engine.whiteToMove
        val mf = lastFrom; val mt = lastTo
        val st = statusText; var go = gameOverText
        val no = moveNo; val th = thinking
        val ww = whiteWins; val bw = blackWins; val dr = draws
        mainHandler.post {
            uiBoard = occ
            uiWhiteToMove = wtm
            lastFrom = mf; lastTo = mt
            statusText = st; gameOverText = go
            moveNo = no; thinking = th
            whiteWins = ww; blackWins = bw; draws = dr
            postInvalidateOnAnimation()
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.rgb(18, 20, 26))
        val w = width.toFloat(); val h = height.toFloat()
        val top = 110f
        val sq = minOf(w - 16f, h - top - 40f) / 8f
        val ox = (w - sq * 8f) / 2f

        var y = 54f
        canvas.drawText("ШАХМАТНОЕ ШОУ: ИИ против ИИ", 24f, y, textPaint)
        y += 32f
        canvas.drawText("Белые $whiteWins — $blackWins чёрные (ничьих $draws)", 24f, y, subPaint)

        for (i in 0 until 64) {
            val r = i / 8; val c = i % 8
            val x = ox + c * sq; val yy = top + r * sq
            sqPaint.color = if ((r + c) % 2 == 0) Color.rgb(120, 124, 140) else Color.rgb(72, 76, 90)
            canvas.drawRect(x, yy, x + sq, yy + sq, sqPaint)
            if (i == lastFrom || i == lastTo) canvas.drawRect(x, yy, x + sq, yy + sq, hlPaint)
            val p = uiBoard[i]
            if (p != 0) {
                piecePaint.textSize = sq * 0.72f
                piecePaint.color = if (p > 0) Color.rgb(245, 248, 255) else Color.rgb(20, 22, 30)
                piecePaint.isFakeBoldText = true
                canvas.drawText(pieceGlyph(p), x + sq / 2f, yy + sq * 0.68f, piecePaint)
            }
        }

        canvas.drawText(
            when {
                gameOverText.isNotEmpty() -> gameOverText
                thinking -> statusText
                else -> statusText
            }, 24f, h - 18f, subPaint)
    }

    private fun pieceGlyph(p: Int): String = when (p) {
        1 -> "♙"; 2 -> "♘"; 3 -> "♗"; 4 -> "♖"; 5 -> "♕"; 6 -> "♔"
        -1 -> "♟"; -2 -> "♞"; -3 -> "♝"; -4 -> "♜"; -5 -> "♛"; -6 -> "♚"
        else -> ""
    }
}
