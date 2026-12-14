package eng.zheksendin.chessbot.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessEngineTest {

    private fun perft(e: ChessEngine, depth: Int): Int {
        if (depth == 0) return 1
        var nodes = 0
        val white = e.whiteToMove
        for (m in e.pseudoMoves()) {
            val undo = e.make(m)
            if (!e.inCheck(white)) nodes += perft(e, depth - 1)
            e.unmake(m, undo)
        }
        return nodes
    }

    @Test
    fun startposPerft() {
        val e = ChessEngine()
        e.reset()
        assertEquals(20, perft(e, 1))
        assertEquals(400, perft(e, 2))
        assertEquals(8902, perft(e, 3))
    }

    @Test
    fun kiwipetePerft() {
        val e = ChessEngine()
        e.reset()
        e.loadFEN("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1")
        assertEquals(48, perft(e, 1))
        assertEquals(2039, perft(e, 2))
    }

    @Test
    fun enPassantPinPerft() {
        val e = ChessEngine()
        e.reset()
        e.loadFEN("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1")
        assertEquals(14, perft(e, 1))
        assertEquals(191, perft(e, 2))
        assertEquals(2812, perft(e, 3))
    }

    @Test
    fun promotionPerft() {
        val e = ChessEngine()
        e.reset()
        e.loadFEN("n1n5/PPPk4/8/8/8/8/4Kppp/5N1N b - - 0 1")
        assertEquals(24, perft(e, 1))
        assertEquals(496, perft(e, 2))
    }

    @Test
    fun findsBackRankMate() {
        val e = ChessEngine()
        e.reset()
        e.loadFEN("6k1/5ppp/8/8/8/8/8/4Q1K1 w - - 0 1")
        val best = e.bestMove(2000)
        assertNotNull(best)
        assertEquals("e1", e.sqName(best!!.from))
        assertEquals("e8", e.sqName(best.to))
    }

    @Test
    fun inferMoveDetectsSimpleMove() {
        val e = ChessEngine()
        e.reset()
        val before = e.occupancy()
        e.make(ChessEngine.Move(52, 36)) // e2-e4
        val after = e.occupancy()
        val reference = ChessEngine()
        reference.reset()
        val inferred = reference.inferMove(before, after)
        assertNotNull(inferred)
        assertEquals(52, inferred!!.from)
        assertEquals(36, inferred.to)
    }

    @Test
    fun inferMoveDetectsCapture() {
        val e = ChessEngine()
        e.reset()
        // 1.e4 d5 2.exd5: проверяем распознавание взятия
        e.make(ChessEngine.Move(52, 36)) // e2-e4
        e.make(ChessEngine.Move(11, 27)) // d7-d5
        val before = e.occupancy()
        e.make(ChessEngine.Move(36, 27)) // e4xd5
        val after = e.occupancy()
        val reference = ChessEngine()
        reference.reset()
        reference.make(ChessEngine.Move(52, 36))
        reference.make(ChessEngine.Move(11, 27))
        val inferred = reference.inferMove(before, after)
        assertNotNull(inferred)
        assertEquals(36, inferred!!.from)
        assertEquals(27, inferred.to)
    }

    @Test
    fun inferMoveDetectsCastling() {
        val e = ChessEngine()
        e.reset()
        // 1.e4 e5 2.Nf3 Nc6 3.Bc4 Bc5 4.O-O
        e.make(ChessEngine.Move(52, 36))
        e.make(ChessEngine.Move(12, 28))
        e.make(ChessEngine.Move(62, 45))
        e.make(ChessEngine.Move(6, 21))
        e.make(ChessEngine.Move(61, 44))
        e.make(ChessEngine.Move(5, 27))
        val before = e.occupancy()
        e.make(ChessEngine.Move(60, 62, isCastle = true)) // O-O
        val after = e.occupancy()
        val reference = ChessEngine()
        reference.reset()
        reference.make(ChessEngine.Move(52, 36))
        reference.make(ChessEngine.Move(12, 28))
        reference.make(ChessEngine.Move(62, 45))
        reference.make(ChessEngine.Move(6, 21))
        reference.make(ChessEngine.Move(61, 44))
        reference.make(ChessEngine.Move(5, 27))
        val inferred = reference.inferMove(before, after)
        assertNotNull(inferred)
        assertTrue(inferred!!.isCastle)
        assertEquals(60, inferred.from)
        assertEquals(62, inferred.to)
    }
}
