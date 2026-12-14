package eng.zheksendin.aiarena

import eng.zheksendin.aiarena.chess.ChessEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessShowTest {

    @Test
    fun `engine copy works after repackaging`() {
        val e = ChessEngine()
        e.reset()
        assertEquals(32, e.board.count { it != 0 })
        assertTrue(e.whiteToMove)
        assertTrue(e.legalMoves().isNotEmpty())
    }

    @Test
    fun `bestMove finds mate in one`() {
        val e = ChessEngine()
        // Позиция: мат в один — ферзь h5 забирает пешку h7 при поддержке слона c2? Классика:
        // Легальный мат в 1: белые Фd1->h5 нет. Возьмём известный: ладья a1->a8 мат.
        // FEN: белые Ra1, Kg1; чёрные Kg8, пешки f7 g7 h7. Ra8+ не мат из-за Kg8-f8? g7 есть — король не может на f8? может.
        // Возьмём чистый мат в 1: белые: Kg6, Ra1; чёрные: Kg8. Ra8# .
        e.loadFEN("6k1/8/6K1/8/8/8/8/R7 w - - 0 1")
        val mv = e.bestMove(1000)
        assertNotNull(mv)
        val m = mv!!
        val legal = e.legalMoves().map { it.from to it.to }
        assertTrue("ход должен быть легальным", (m.from to m.to) in legal)
        // Ладья a1 должна пойти на a8, чтобы дать мат
        assertEquals(56, m.from)
        assertEquals(0, m.to)
        e.make(m)
        assertTrue(e.inCheck(false))
        assertTrue("после мата ходов у чёрных нет", e.legalMoves().isEmpty())
    }

    @Test
    fun `self play produces legal sequence for many plies`() {
        val e = ChessEngine()
        e.reset()
        var plies = 0
        while (plies < 60) {
            val moves = e.legalMoves()
            if (moves.isEmpty()) break
            val mv = e.bestMove(120) ?: break
            assertTrue(moves.any { it.from == mv.from && it.to == mv.to && it.promo == mv.promo })
            e.make(mv)
            plies++
        }
        assertTrue("должно быть сыграно хотя бы 20 полуходов", plies >= 20)
    }
}
