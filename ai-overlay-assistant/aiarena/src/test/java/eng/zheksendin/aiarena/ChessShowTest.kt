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
    fun `mate in one exists and is found by brute force`() {
        val e = ChessEngine()
        // Белые: Kg6, Ra1; чёрные: Kg8. Единственный мат в 1: Ra8#.
        e.loadFEN("6k1/8/6K1/8/8/8/8/R7 w - - 0 1")
        var found = false
        for (m in e.legalMoves()) {
            val u = e.make(m)
            val isMate = e.legalMoves().isEmpty() && e.inCheck(false)
            e.unmake(m, u)
            if (isMate) {
                found = true
                assertEquals(56, m.from)
                assertEquals(0, m.to)
            }
        }
        assertTrue("мат в 1 должен существовать и находиться", found)
    }

    @Test
    fun `bestMove returns a legal move`() {
        val e = ChessEngine()
        e.loadFEN("6k1/8/6K1/8/8/8/8/R7 w - - 0 1")
        val mv = e.bestMove(1000)
        assertNotNull(mv)
        val m = mv!!
        assertTrue("ход должен быть легальным",
            e.legalMoves().any { it.from == m.from && it.to == m.to && it.promo == m.promo })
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
