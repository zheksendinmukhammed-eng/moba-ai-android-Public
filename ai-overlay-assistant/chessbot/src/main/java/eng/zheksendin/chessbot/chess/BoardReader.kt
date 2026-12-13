package eng.zheksendin.chessbot.chess

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Читает занятость клеток (0 пусто / 1 белая / -1 чёрная) со скриншота.
 * rect — нормализованные (0..1) границы доски на экране.
 * Ядро отделено от Bitmap, чтобы гонять в JVM-тестах.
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

        val contrast = FloatArray(64)
        val medianLum = FloatArray(64)
        val bgLum = FloatArray(64)
        val spread = FloatArray(64)

        for (sq in 0 until 64) {
            val r = sq / 8
            val f = sq % 8
            val x0 = left + f * cellW
            val y0 = top + r * cellH

            val ring = FloatArray(16)
            var ringN = 0
            for (i in 0..3) {
                val t = 0.06f + 0.2933f * i
                ring[ringN++] = lumAt(x0 + cellW * t, y0 + cellH * 0.05f)
                ring[ringN++] = lumAt(x0 + cellW * t, y0 + cellH * 0.95f)
                ring[ringN++] = lumAt(x0 + cellW * 0.05f, y0 + cellH * t)
                ring[ringN++] = lumAt(x0 + cellW * 0.95f, y0 + cellH * t)
            }
            bgLum[sq] = median(ring, ringN)

            val content = FloatArray(81)
            var n = 0
            for (i in 0..8) {
                for (j in 0..8) {
                    val px = x0 + cellW * (0.28f + 0.44f * i / 8f)
                    val py = y0 + cellH * (0.28f + 0.44f * j / 8f)
                    content[n++] = lumAt(px, py)
                }
            }
            medianLum[sq] = median(content, n)
            var mean = 0f
            var mn = Float.MAX_VALUE
            var mx = -Float.MAX_VALUE
            for (i in 0 until n) {
                mean += content[i]
                if (content[i] < mn) mn = content[i]
                if (content[i] > mx) mx = content[i]
            }
            mean /= n
            spread[sq] = mx - mn
            var acc = 0f
            for (i in 0 until n) {
                val d = content[i] - mean
                acc += d * d
            }
            contrast[sq] = sqrt(acc / n)
        }

        val sorted = contrast.copyOf()
        sorted.sort()
        val threshold = max(6f, (sorted[31] + sorted[32]) / 2f)

        val occupied = BooleanArray(64)
        for (sq in 0 until 64) {
            occupied[sq] = contrast[sq] >= threshold ||
                kotlin.math.abs(medianLum[sq] - bgLum[sq]) >= 14f ||
                spread[sq] >= 30f
        }

        var globalMid = Float.NaN
        val emptyBg = FloatArray(64)
        var emptyN = 0
        for (sq in 0 until 64) if (!occupied[sq]) {
            emptyBg[emptyN++] = bgLum[sq]
        }
        if (emptyN >= 4) {
            val se = emptyBg.copyOf(emptyN)
            se.sort()
            val half = (se[emptyN / 2 - 1] + se[emptyN / 2]) / 2f
            val lights = FloatArray(emptyN)
            val darks = FloatArray(emptyN)
            var ln = 0
            var dn = 0
            for (i in 0 until emptyN) {
                if (se[i] > half) lights[ln++] = se[i] else darks[dn++] = se[i]
            }
            if (ln > 0 && dn > 0) {
                globalMid = (median(lights, ln) + median(darks, dn)) / 2f
            }
        }

        val occ = IntArray(64)
        for (sq in 0 until 64) {
            if (!occupied[sq]) {
                occ[sq] = 0
            } else {
                val dist = kotlin.math.abs(medianLum[sq] - bgLum[sq])
                occ[sq] = when {
                    dist >= 8f -> if (medianLum[sq] >= bgLum[sq]) 1 else -1
                    !globalMid.isNaN() -> if (medianLum[sq] >= globalMid) 1 else -1
                    else -> if (medianLum[sq] >= bgLum[sq]) 1 else -1
                }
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
