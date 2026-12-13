package eng.zheksendin.chessbot.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Проверяет чтение доски на синтетическом «скриншоте»: 8x8 клеток двух
 * цветов, фигуры — светлые и тёмные диски в центре клеток.
 */
class BoardReaderTest {

    private val w = 900
    private val h = 1600
    private val left = 30f
    private val top = 480f
    private val size = 840f

    // Начальная расстановка: rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR
    private val startRows = listOf(
        "rnbqkbnr", "pppppppp", "........", "........",
        "........", "........", "PPPPPPPP", "RNBQKBNR"
    )

    private fun squareAt(x: Float, y: Float): Int {
        if (x < left || y < top || x >= left + size || y >= top + size) return -1
        val f = ((x - left) / (size / 8f)).toInt().coerceIn(0, 7)
        val r = ((y - top) / (size / 8f)).toInt().coerceIn(0, 7)
        return r * 8 + f
    }

    private fun buildLumFunction(pieces: Map<Int, Char>): (Float, Float) -> Float {
        val pieceRadius = (size / 8f) * 0.33f
        return { xf, yf ->
            val sq = squareAt(xf, yf)
            if (sq < 0) 200f
            else {
                val r = sq / 8
                val f = sq % 8
                val lightSquare = (r + f) % 2 == 0
                val bg = if (lightSquare) 235f else 118f
                val cx = left + (f + 0.5f) * (size / 8f)
                val cy = top + (r + 0.5f) * (size / 8f)
                val dx = xf - cx
                val dy = yf - cy
                if (dx * dx + dy * dy < pieceRadius * pieceRadius) {
                    val ch = pieces[sq]
                    when {
                        ch == null -> bg
                        dx * dx + dy * dy > (pieceRadius * 0.78f) * (pieceRadius * 0.78f) -> 60f
                        ch.isUpperCase() -> 250f
                        else -> 25f
                    }
                } else bg
            }
        }
    }

    private fun expectedOccupancy(pieces: Map<Int, Char>): IntArray =
        IntArray(64) { i ->
            val ch = pieces[i]
            if (ch == null) 0 else if (ch.isUpperCase()) 1 else -1
        }

    private fun piecesFromRows(rows: List<String>): Map<Int, Char> {
        val map = mutableMapOf<Int, Char>()
        for (r in rows.indices) {
            for (f in rows[r].indices) {
                val ch = rows[r][f]
                if (ch != '.') map[r * 8 + f] = ch
            }
        }
        return map
    }

    private val rect = BoardReader.BoardRect(
        left / w, top / h, (left + size) / w, (top + size) / h, false
    )

    @Test
    fun readsStartingPosition() {
        val pieces = piecesFromRows(startRows)
        val lum = buildLumFunction(pieces)
        val occ = BoardReader.readFromLuminance(lum, w, h, rect)
        assertNotNull(occ)
        assertEquals(expectedOccupancy(pieces).toList(), occ!!.toList())
    }

    @Test
    fun readsPositionAfterE4() {
        val rows = listOf(
            "rnbqkbnr", "pppppppp", "........", "........",
            "....P...", "........", "PPPP.PPP", "RNBQKBNR"
        )
        val pieces = piecesFromRows(rows)
        val lum = buildLumFunction(pieces)
        val occ = BoardReader.readFromLuminance(lum, w, h, rect)
        assertEquals(expectedOccupancy(pieces).toList(), occ!!.toList())
    }

    @Test
    fun readsEndgameWithFewPieces() {
        val rows = listOf(
            "........", "........", "........", "........",
            "........", "....q...", "...K....", "........"
        )
        val pieces = piecesFromRows(rows)
        val lum = buildLumFunction(pieces)
        val occ = BoardReader.readFromLuminance(lum, w, h, rect)
        assertEquals(expectedOccupancy(pieces).toList(), occ!!.toList())
    }

    @Test
    fun flippedRectMirrorsResult() {
        val rows = listOf(
            "RNBQKBNR", "PPPPPPPP", "........", "........",
            "........", "........", "pppppppp", "rnbqkbnr"
        )
        val pieces = piecesFromRows(rows)
        val lum = buildLumFunction(pieces)
        val flippedRect = BoardReader.BoardRect(rect.leftF, rect.topF, rect.rightF, rect.bottomF, true)
        val occ = BoardReader.readFromLuminance(lum, w, h, flippedRect)!!
        val expected = expectedOccupancy(pieces)
        for (sq in 0 until 64) {
            val r = sq / 8
            val f = sq % 8
            assertEquals(expected[(7 - r) * 8 + (7 - f)], occ[sq])
        }
    }
}
