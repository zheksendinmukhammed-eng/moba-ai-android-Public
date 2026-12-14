package eng.zheksendin.chessbot.chess

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Читает занятость клеток (0 пусто / 1 белая / -1 чёрная) со скриншота.
 * rect — нормализованные (0..1) границы доски на экране.
 * Ядро отделено от Bitmap, чтобы гонять в JVM-тестах.
 *
 * Принцип: у каждой клетки берём сэмплы центральной зоны. Пиксели фигуры —
 * те, что не совпадают с цветами двух пустых квадратов доски (они вычисляются
 * из самой доски). Фигура есть, если таких пикселей достаточно; цвет фигуры —
 * по их медиане. Работает на любой доске: chess.com, lichess, свои.
 */
object BoardReader {

    data class BoardRect(
        val leftF: Float, val topF: Float,
        val rightF: Float, val bottomF: Float,
        val flipped: Boolean
    )

    fun readOccupancy(screen: Bitmap, rect: BoardRect): IntArray? =
        readFromLuminance({ xf, yf -> lumAt(screen, xf, yf) }, screen.width, screen.height, rect)

    /** Ядро: получает функцию яркости экрана в произвольной точке (0..w, 0..h). */
    fun readFromLuminance(
        lumAt: (Float, Float) -> Float,
        w: Int, h: Int,
        rect: BoardRect
    ): IntArray? {
        val left = (rect.leftF * w).toInt().coerceIn(0, w - 2)
        val top = (rect.topF * h).toInt().coerceIn(0, h - 2)
        val right = (rect.rightF * w).toInt().coerceIn(left + 1, w)
        val bottom = (rect.bottomF * h).toInt().coerceIn(top + 1, h)
        val bw = right - left
        val bh = bottom - top
        if (bw < 120 || bh < 120) return null
        val cellW = bw / 8f
        val cellH = bh / 8f

        val medLum = FloatArray(64)
        val spread = FloatArray(64)

        for (sq in 0 until 64) {
            val r = sq / 8
            val f = sq % 8
            val x0 = left + f * cellW
            val y0 = top + r * cellH

            val content = FloatArray(49)
            var n = 0
            var mn = Float.MAX_VALUE
            var mx = -Float.MAX_VALUE
            for (i in 0..6) {
                for (j in 0..6) {
                    val v = lumAt(x0 + cellW * (0.18f + 0.64f * i / 6f), y0 + cellH * (0.18f + 0.64f * j / 6f))
                    content[n++] = v
                    if (v < mn) mn = v
                    if (v > mx) mx = v
                }
            }
            medLum[sq] = median(content, n)
            spread[sq] = mx - mn
        }

        var lightMed = 230f
        var darkMed = 120f
        val emptyMed = ArrayList<Float>(64)
        for (sq in 0 until 64) {
            if (spread[sq] < 30f) emptyMed.add(medLum[sq])
        }
        if (emptyMed.size >= 8) {
            emptyMed.sort()
            val half = emptyMed[emptyMed.size / 2]
            val lights = ArrayList<Float>()
            val darks = ArrayList<Float>()
            for (v in emptyMed) {
                if (v > half) lights.add(v) else darks.add(v)
            }
            if (lights.isNotEmpty() && darks.isNotEmpty()) {
                lightMed = lights[lights.size / 2]
                darkMed = darks[darks.size / 2]
            }
        }
        val mid = (lightMed + darkMed) / 2f

        val occ = IntArray(64)
        for (sq in 0 until 64) {
            val r = sq / 8
            val f = sq % 8
            val x0 = left + f * cellW
            val y0 = top + r * cellH
            val piecePixels = ArrayList<Float>(49)
            for (i in 0..6) {
                for (j in 0..6) {
                    val v = lumAt(x0 + cellW * (0.18f + 0.64f * i / 6f), y0 + cellH * (0.18f + 0.64f * j / 6f))
                    if (Math.abs(v - lightMed) >= 12f && Math.abs(v - darkMed) >= 12f) {
                        piecePixels.add(v)
                    }
                }
            }
            if (piecePixels.size >= 6) {
                piecePixels.sort()
                val pieceLum = piecePixels[piecePixels.size / 2]
                occ[sq] = if (pieceLum >= mid) 1 else -1
            }
        }
        return if (rect.flipped) flip(occ) else occ
    }

    private fun flip(occ: IntArray): IntArray {
        val out = IntArray(64)
        for (sq in 0 until 64) {
            val r = sq / 8
            val f = sq % 8
            out[(7 - r) * 8 + (7 - f)] = occ[sq]
        }
        return out
    }

    private fun lumAt(bmp: Bitmap, xf: Float, yf: Float): Float {
        val x = xf.toInt().coerceIn(0, bmp.width - 1)
        val y = yf.toInt().coerceIn(0, bmp.height - 1)
        val c = bmp.getPixel(x, y)
        return 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
    }

    private fun median(values: FloatArray, n: Int): Float {
        if (n <= 0) return 0f
        val copy = values.copyOf(n)
        copy.sort()
        return if (n % 2 == 1) copy[n / 2] else (copy[n / 2 - 1] + copy[n / 2]) / 2f
    }
}
