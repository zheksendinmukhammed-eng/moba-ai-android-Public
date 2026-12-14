package eng.zheksendin.chessbot.chess

/**
 * Полностью офлайн шахматный движок: генерация ходов + поиск (negamax c альфа-бета
 * отсечением и форсированным вариантом). Ноль зависимостей, ноль сети.
 * Доска: индекс 0 = a8 (левый верхний), 63 = h1. Белые идут в сторону индекса 0.
 * Фигуры: положительные = белые, отрицательные = чёрные. 1=пешка 2=конь 3=слон 4=ладья 5=ферзь 6=король.
 */
class ChessEngine {

    data class Move(
        val from: Int, val to: Int,
        val promo: Int = 0,
        val isEP: Boolean = false,
        val isCastle: Boolean = false
    )

    data class Undo(
        val captured: Int, val capturedSq: Int,
        val castling: Int, val ep: Int
    )

    val board = IntArray(64)
    var whiteToMove = true
        private set
    private var castling = 0
    private var ep = -1

    fun reset() {
        val back = intArrayOf(4, 2, 3, 5, 6, 3, 2, 4)
        java.util.Arrays.fill(board, 0)
        for (f in 0..7) {
            board[f] = -back[f]
            board[8 + f] = -1
            board[48 + f] = 1
            board[56 + f] = back[f]
        }
        whiteToMove = true
        castling = 0b1111
        ep = -1
    }

    /**
     * Определяет, какой ход был сделан, сравнивая занятость клеток до и после.
     * occ: 0 = пусто, 1 = белая фигура, -1 = чёрная. Возвращает ход или null.
     */
    fun inferMove(before: IntArray, after: IntArray): Move? {
        val matches = ArrayList<Move>(4)
        val occ = IntArray(64)
        for (m in legalMoves()) {
            System.arraycopy(before, 0, occ, 0, 64)
            occ[m.from] = 0
            if (m.isEP) {
                val capSq = if (whiteToMove) m.to + 8 else m.to - 8
                occ[capSq] = 0
            }
            occ[m.to] = if (whiteToMove) 1 else -1
            if (m.isCastle) {
                when (m.to) {
                    62 -> { occ[63] = 0; occ[61] = 1 }
                    58 -> { occ[56] = 0; occ[59] = 1 }
                    6 -> { occ[7] = 0; occ[5] = -1 }
                    2 -> { occ[0] = 0; occ[3] = -1 }
                }
            }
            if (occ.contentEquals(after)) matches.add(m)
        }
        if (matches.isEmpty()) return null
        return matches.firstOrNull { it.promo == QUEEN } ?: matches[0]
    }

    /** Занятость клеток текущей позиции: 0 пусто, 1 белая, -1 чёрная. */
    fun occupancy(): IntArray = IntArray(64) { i ->
        val p = board[i]
        if (p > 0) 1 else if (p < 0) -1 else 0
    }

    /** Загрузка позиции из FEN-строки. */
    fun loadFEN(fen: String) {
        java.util.Arrays.fill(board, 0)
        val parts = fen.trim().split(Regex("\\s+"))
        val rows = parts[0].split("/")
        for (r in rows.indices) {
            var f = 0
            for (ch in rows[r]) {
                if (ch in '1'..'8') {
                    f += ch - '0'
                    continue
                }
                val type = when (ch.lowercaseChar()) {
                    'p' -> PAWN
                    'n' -> KNIGHT
                    'b' -> BISHOP
                    'r' -> ROOK
                    'q' -> QUEEN
                    else -> KING
                }
                board[r * 8 + f] = if (ch.isUpperCase()) type else -type
                f++
            }
        }
        whiteToMove = parts[1] != "b"
        castling = 0
        if (parts.size > 2 && parts[2] != "-") {
            if ('K' in parts[2]) castling = castling or 1
            if ('Q' in parts[2]) castling = castling or 2
            if ('k' in parts[2]) castling = castling or 4
            if ('q' in parts[2]) castling = castling or 8
        }
        ep = -1
        if (parts.size > 3 && parts[3] != "-") {
            val file = parts[3][0] - 'a'
            val rank = parts[3][1] - '0'
            ep = (8 - rank) * 8 + file
        }
    }

    fun isWhitePiece(p: Int): Boolean = p > 0

    /** Копия позиции для поиска в отдельном потоке. */
    fun snapshot(): ChessEngine {
        val e = ChessEngine()
        System.arraycopy(board, 0, e.board, 0, 64)
        e.whiteToMove = whiteToMove
        e.castling = castling
        e.ep = ep
        return e
    }

    fun sqName(i: Int): String =
        "${'a' + (i % 8)}${8 - i / 8}"

    private fun sameSide(a: Int, b: Int): Boolean = a != 0 && b != 0 && (a > 0) == (b > 0)

    private fun onBoard(r: Int, f: Int): Boolean = r in 0..7 && f in 0..7

    private fun attackedBy(sq: Int, byWhite: Boolean): Boolean {
        val r0 = sq / 8
        val f0 = sq % 8
        val sgn = if (byWhite) 1 else -1
        val pr = if (byWhite) r0 + 1 else r0 - 1
        for (df in intArrayOf(-1, 1)) {
            val f = f0 + df
            if (onBoard(pr, f) && board[pr * 8 + f] == sgn * PAWN) return true
        }
        for (d in KNIGHT_D) { val dr = d[0]; val df = d[1]
            val r = r0 + dr
            val f = f0 + df
            if (onBoard(r, f) && board[r * 8 + f] == sgn * KNIGHT) return true
        }
        for (d in KING_D) { val dr = d[0]; val df = d[1]
            val r = r0 + dr
            val f = f0 + df
            if (onBoard(r, f) && board[r * 8 + f] == sgn * KING) return true
        }
        for (d in BISHOP_D) { val dr = d[0]; val df = d[1]
            var r = r0 + dr
            var f = f0 + df
            while (onBoard(r, f)) {
                val p = board[r * 8 + f]
                if (p != 0) {
                    if (p == sgn * BISHOP || p == sgn * QUEEN) return true
                    break
                }
                r += dr; f += df
            }
        }
        for (d in ROOK_D) { val dr = d[0]; val df = d[1]
            var r = r0 + dr
            var f = f0 + df
            while (onBoard(r, f)) {
                val p = board[r * 8 + f]
                if (p != 0) {
                    if (p == sgn * ROOK || p == sgn * QUEEN) return true
                    break
                }
                r += dr; f += df
            }
        }
        return false
    }

    private fun kingSq(white: Boolean): Int {
        val target = if (white) KING else -KING
        for (i in 0 until 64) if (board[i] == target) return i
        return -1
    }

    fun inCheck(white: Boolean): Boolean {
        val ks = kingSq(white)
        return ks >= 0 && attackedBy(ks, !white)
    }

    fun pseudoMoves(): List<Move> {
        val moves = ArrayList<Move>(48)
        val white = whiteToMove
        for (i in 0 until 64) {
            val p = board[i]
            if (p == 0 || (p > 0) != white) continue
            val r0 = i / 8
            val f0 = i % 8
            val type = kotlin.math.abs(p)
            if (type == PAWN) {
                val dir = if (white) -1 else 1
                val startRank = if (white) 6 else 1
                val promoRank = if (white) 0 else 7
                val one = i + dir * 8
                if (onBoard(one / 8, one % 8) && board[one] == 0) {
                    if (one / 8 == promoRank) {
                        for (promo in PROMOS) moves.add(Move(i, one, promo))
                    } else {
                        moves.add(Move(i, one))
                        val two = i + dir * 16
                        if (r0 == startRank && board[two] == 0) moves.add(Move(i, two))
                    }
                }
                for (df in intArrayOf(-1, 1)) {
                    val f = f0 + df
                    if (!onBoard(r0 + dir, f)) continue
                    val t = (r0 + dir) * 8 + f
                    val tp = board[t]
                    if (tp != 0 && (tp > 0) != white) {
                        if (t / 8 == promoRank) {
                            for (promo in PROMOS) moves.add(Move(i, t, promo))
                        } else moves.add(Move(i, t))
                    } else if (t == ep && tp == 0) {
                        moves.add(Move(i, t, isEP = true))
                    }
                }
            } else if (type == KNIGHT || type == KING) {
                val deltas = if (type == KNIGHT) KNIGHT_D else KING_D
                for (d in deltas) { val dr = d[0]; val df = d[1]
                    val r = r0 + dr
                    val f = f0 + df
                    if (!onBoard(r, f)) continue
                    val t = r * 8 + f
                    if (!sameSide(p, board[t])) moves.add(Move(i, t))
                }
            } else {
                val dirs = when (type) {
                    BISHOP -> BISHOP_D
                    ROOK -> ROOK_D
                    else -> BISHOP_D + ROOK_D
                }
                for (d in dirs) { val dr = d[0]; val df = d[1]
                    var r = r0 + dr
                    var f = f0 + df
                    while (onBoard(r, f)) {
                        val t = r * 8 + f
                        val tp = board[t]
                        if (tp == 0) {
                            moves.add(Move(i, t))
                        } else {
                            if (!sameSide(p, tp)) moves.add(Move(i, t))
                            break
                        }
                        r += dr; f += df
                    }
                }
            }
        }
        if (white) {
            if ((castling and 1) != 0 && board[61] == 0 && board[62] == 0 &&
                board[60] == KING && board[63] == ROOK &&
                !attackedBy(60, false) && !attackedBy(61, false) && !attackedBy(62, false)
            ) moves.add(Move(60, 62, isCastle = true))
            if ((castling and 2) != 0 && board[59] == 0 && board[58] == 0 && board[57] == 0 &&
                board[60] == KING && board[56] == ROOK &&
                !attackedBy(60, false) && !attackedBy(59, false) && !attackedBy(58, false)
            ) moves.add(Move(60, 58, isCastle = true))
        } else {
            if ((castling and 4) != 0 && board[5] == 0 && board[6] == 0 &&
                board[4] == -KING && board[7] == -ROOK &&
                !attackedBy(4, true) && !attackedBy(5, true) && !attackedBy(6, true)
            ) moves.add(Move(4, 6, isCastle = true))
            if ((castling and 8) != 0 && board[3] == 0 && board[2] == 0 && board[1] == 0 &&
                board[4] == -KING && board[0] == -ROOK &&
                !attackedBy(4, true) && !attackedBy(3, true) && !attackedBy(2, true)
            ) moves.add(Move(4, 2, isCastle = true))
        }
        return moves
    }

    fun make(m: Move): Undo {
        val p = board[m.from]
        val undo = if (m.isEP) {
            val capSq = if (whiteToMove) m.to + 8 else m.to - 8
            val u = Undo(board[capSq], capSq, castling, ep)
            board[capSq] = 0
            u
        } else if (board[m.to] != 0) {
            Undo(board[m.to], m.to, castling, ep)
        } else {
            Undo(0, -1, castling, ep)
        }
        applyRest(m, p, undo)
        return undo
    }

    private fun applyRest(m: Move, p: Int, undo: Undo) {
        board[m.to] = if (m.promo != 0) {
            if (whiteToMove) m.promo else -m.promo
        } else p
        board[m.from] = 0
        if (m.isCastle) {
            when (m.to) {
                62 -> { board[63] = 0; board[61] = ROOK }
                58 -> { board[56] = 0; board[59] = ROOK }
                6 -> { board[7] = 0; board[5] = -ROOK }
                2 -> { board[0] = 0; board[3] = -ROOK }
            }
        }
        ep = if (kotlin.math.abs(p) == PAWN && kotlin.math.abs(m.to - m.from) == 16) {
            (m.from + m.to) / 2
        } else -1
        if (p == KING) castling = castling and 0b0011.inv()
        if (p == -KING) castling = castling and 0b1100.inv()
        if (m.from == 63 || m.to == 63) castling = castling and 1.inv()
        if (m.from == 56 || m.to == 56) castling = castling and 2.inv()
        if (m.from == 7 || m.to == 7) castling = castling and 4.inv()
        if (m.from == 0 || m.to == 0) castling = castling and 8.inv()
        whiteToMove = !whiteToMove
    }

    fun unmake(m: Move, undo: Undo) {
        whiteToMove = !whiteToMove
        val moved = board[m.to]
        board[m.from] = if (m.promo != 0) {
            if (whiteToMove) PAWN else -PAWN
        } else moved
        board[m.to] = 0
        if (undo.capturedSq >= 0 && !m.isEP) board[undo.capturedSq] = undo.captured
        if (m.isEP) {
            val capSq = if (whiteToMove) m.to + 8 else m.to - 8
            board[capSq] = undo.captured
        }
        if (m.isCastle) {
            when (m.to) {
                62 -> { board[61] = 0; board[63] = ROOK }
                58 -> { board[59] = 0; board[56] = ROOK }
                6 -> { board[5] = 0; board[7] = -ROOK }
                2 -> { board[3] = 0; board[0] = -ROOK }
            }
        }
        castling = undo.castling
        ep = undo.ep
    }

    fun legalMoves(): List<Move> {
        val out = ArrayList<Move>()
        val white = whiteToMove
        for (m in pseudoMoves()) {
            val undo = make(m)
            if (!inCheck(white)) out.add(m)
            unmake(m, undo)
        }
        return out
    }

    private fun evaluate(): Int {
        var score = 0
        for (i in 0 until 64) {
            val p = board[i]
            if (p == 0) continue
            val t = kotlin.math.abs(p)
            val mirror = if (p > 0) i else (56 - 8 * (i / 8)) + (i % 8)
            var v = VAL[t]
            when (t) {
                PAWN -> v += PST_PAWN[mirror]
                KNIGHT -> v += PST_KNIGHT[mirror]
                KING -> v += PST_KING[mirror]
            }
            score += if (p > 0) v else -v
        }
        return if (whiteToMove) score else -score
    }

    private fun scoreMove(m: Move): Int {
        var s = 0
        val victim = if (m.isEP) PAWN else kotlin.math.abs(board[m.to])
        if (victim != 0) s = 10 * VAL[victim] - VAL[kotlin.math.abs(board[m.from])]
        if (m.promo != 0) s += VAL[m.promo]
        return s
    }

    private fun orderMoves(moves: List<Move>): List<Move> =
        moves.sortedByDescending { scoreMove(it) }

    private fun quiescence(alphaIn: Int, betaIn: Int): Int {
        var alpha = alphaIn
        val beta = betaIn
        val white = whiteToMove
        if (inCheck(white)) {
            var any = false
            for (m in orderMoves(pseudoMoves())) {
                val undo = make(m)
                if (inCheck(white)) { unmake(m, undo); continue }
                any = true
                val score = -quiescence(-beta, -alpha)
                unmake(m, undo)
                if (score >= beta) return beta
                if (score > alpha) alpha = score
            }
            return if (!any) MATE_SCORE else alpha
        }
        val stand = evaluate()
        if (stand >= beta) return beta
        if (stand > alpha) alpha = stand
        val caps = pseudoMoves().filter { it.isEP || board[it.to] != 0 || it.promo != 0 }
        for (m in orderMoves(caps)) {
            val undo = make(m)
            if (inCheck(white)) { unmake(m, undo); continue }
            val score = -quiescence(-beta, -alpha)
            unmake(m, undo)
            if (score >= beta) return beta
            if (score > alpha) alpha = score
        }
        return alpha
    }

    private fun negamax(depth: Int, alphaIn: Int, beta: Int): Int {
        if (depth == 0) return quiescence(alphaIn, beta)
        var alpha = alphaIn
        val white = whiteToMove
        var any = false
        for (m in orderMoves(pseudoMoves())) {
            val undo = make(m)
            if (inCheck(white)) { unmake(m, undo); continue }
            any = true
            val score = -negamax(depth - 1, -beta, -alpha)
            unmake(m, undo)
            if (score >= beta) return beta
            if (score > alpha) alpha = score
        }
        if (!any) return if (inCheck(white)) MATE_SCORE + depth else 0
        return alpha
    }

    /** Лучший ход; время поиска ограничено budgetMs (считается в фоне). */
    fun bestMove(budgetMs: Long = 900): Move? {
        val moves = legalMoves()
        if (moves.isEmpty()) return null
        val start = System.currentTimeMillis()
        var best: Move? = null
        var depth = 1
        while (depth <= 6) {
            var localBest: Move? = null
            var alpha = Int.MIN_VALUE / 2
            val ordered = if (best != null) {
                listOf(best) + moves.filter { it != best }
            } else orderMoves(moves)
            for (m in ordered) {
                val undo = make(m)
                val score = -negamax(depth - 1, Int.MIN_VALUE / 2, -alpha)
                unmake(m, undo)
                if (score > alpha) { alpha = score; localBest = m }
                if (depth > 1 && System.currentTimeMillis() - start > budgetMs) break
            }
            if (localBest != null) best = localBest
            if (depth > 1 && System.currentTimeMillis() - start > budgetMs) break
            depth++
        }
        return best
    }

    companion object {
        const val PAWN = 1
        const val KNIGHT = 2
        const val BISHOP = 3
        const val ROOK = 4
        const val QUEEN = 5
        const val KING = 6
        val PROMOS = intArrayOf(QUEEN, ROOK, BISHOP, KNIGHT)
        const val MATE_SCORE = -100000

        private val KNIGHT_D = arrayOf(
            intArrayOf(-2, -1), intArrayOf(-2, 1), intArrayOf(-1, -2), intArrayOf(-1, 2),
            intArrayOf(1, -2), intArrayOf(1, 2), intArrayOf(2, -1), intArrayOf(2, 1)
        )
        private val KING_D = arrayOf(
            intArrayOf(-1, -1), intArrayOf(-1, 0), intArrayOf(-1, 1), intArrayOf(0, -1),
            intArrayOf(0, 1), intArrayOf(1, -1), intArrayOf(1, 0), intArrayOf(1, 1)
        )
        private val BISHOP_D = arrayOf(
            intArrayOf(-1, -1), intArrayOf(-1, 1), intArrayOf(1, -1), intArrayOf(1, 1)
        )
        private val ROOK_D = arrayOf(
            intArrayOf(-1, 0), intArrayOf(1, 0), intArrayOf(0, -1), intArrayOf(0, 1)
        )
        private val VAL = intArrayOf(0, 100, 320, 330, 500, 900, 0)

        private val PST_PAWN = intArrayOf(
            0, 0, 0, 0, 0, 0, 0, 0, 50, 50, 50, 50, 50, 50, 50, 50,
            10, 10, 20, 30, 30, 20, 10, 10, 5, 5, 10, 25, 25, 10, 5, 5,
            0, 0, 0, 20, 20, 0, 0, 0, 5, -5, -10, 0, 0, -10, -5, 5,
            5, 10, 10, -20, -20, 10, 10, 5, 0, 0, 0, 0, 0, 0, 0, 0
        )
        private val PST_KNIGHT = intArrayOf(
            -50, -40, -30, -30, -30, -30, -40, -50, -40, -20, 0, 0, 0, 0, -20, -40,
            -30, 0, 10, 15, 15, 10, 0, -30, -30, 5, 15, 20, 20, 15, 5, -30,
            -30, 0, 15, 20, 20, 15, 0, -30, -30, 5, 10, 15, 15, 10, 5, -30,
            -40, -20, 0, 5, 5, 0, -20, -40, -50, -40, -30, -30, -30, -30, -40, -50
        )
        private val PST_KING = intArrayOf(
            -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30,
            -20, -30, -30, -40, -40, -30, -30, -20, -10, -20, -20, -20, -20, -20, -20, -10,
            20, 20, 0, 0, 0, 0, 20, 20, 20, 30, 10, 0, 0, 10, 30, 20
        )
    }
}
