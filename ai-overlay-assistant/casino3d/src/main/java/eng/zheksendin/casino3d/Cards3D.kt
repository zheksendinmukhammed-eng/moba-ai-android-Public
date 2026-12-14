package eng.zheksendin.casino3d

import kotlin.random.Random

object UIC {
    val GREEN = 0xFF1FA05A.toInt()
    val RED = 0xFFD63A3A.toInt()
    val DARK = 0xFF1B1E27.toInt()
}

data class Card(val rank: Int, val suit: Int) {
    val suitChar: String
        get() = arrayOf("♠", "♥", "♦", "♣")[suit]
    val isRed: Boolean
        get() = suit == 1 || suit == 2
    val label: String
        get() = when (rank) {
            14 -> "A"
            13 -> "K"
            12 -> "Q"
            11 -> "J"
            else -> rank.toString()
        }

    fun blackjackValue(): Int = if (rank >= 10) 10 else rank
}

class Deck(nDecks: Int = 1) {
    private val cards = ArrayList<Card>()

    init {
        repeat(nDecks) {
            for (s in 0..3) for (r in 2..14) cards.add(Card(r, s))
        }
        shuffle()
    }

    fun shuffle() {
        cards.shuffle(Random)
    }

    fun draw(): Card {
        if (cards.isEmpty()) {
            for (s in 0..3) for (r in 2..14) cards.add(Card(r, s))
            shuffle()
        }
        return cards.removeAt(cards.size - 1)
    }
}

object PokerEval {

    fun score(h: List<Card>): Long {
        val cnt = HashMap<Int, Int>()
        for (cd in h) cnt[cd.rank] = (cnt[cd.rank] ?: 0) + 1
        val groups = cnt.entries.sortedWith(
            compareByDescending<Map.Entry<Int, Int>> { it.value }.thenByDescending { it.key }
        )
        val isFlush = h.map { it.suit }.toSet().size == 1
        val rs = h.map { it.rank }.distinct().sorted()
        val wheel = rs == listOf(2, 3, 4, 5, 14)
        val isStraight = (rs.size == 5 && rs[4] - rs[0] == 4) || wheel

        val category: Int
        val tie: List<Int>
        if (isStraight && isFlush) {
            category = 8
            tie = listOf(if (wheel) 5 else rs[4])
        } else if (groups[0].value == 4) {
            category = 7
            tie = listOf(groups[0].key, groups[1].key)
        } else if (groups[0].value == 3 && groups.size > 1 && groups[1].value == 2) {
            category = 6
            tie = listOf(groups[0].key, groups[1].key)
        } else if (isFlush) {
            category = 5
            tie = h.map { it.rank }.sortedDescending()
        } else if (isStraight) {
            category = 4
            tie = listOf(if (wheel) 5 else rs[4])
        } else if (groups[0].value == 3) {
            category = 3
            tie = groups.map { it.key }
        } else if (groups[0].value == 2 && groups.size > 1 && groups[1].value == 2) {
            category = 2
            tie = groups.map { it.key }
        } else if (groups[0].value == 2) {
            category = 1
            tie = groups.map { it.key }
        } else {
            category = 0
            tie = h.map { it.rank }.sortedDescending()
        }

        var s = category.toLong()
        val t = tie + List((5 - tie.size).coerceAtLeast(0)) { 0 }
        for (k in t) s = s * 15L + k
        return s
    }

    fun name(h: List<Card>): String {
        val cnt = HashMap<Int, Int>()
        for (cd in h) cnt[cd.rank] = (cnt[cd.rank] ?: 0) + 1
        val groups = cnt.entries.sortedWith(
            compareByDescending<Map.Entry<Int, Int>> { it.value }.thenByDescending { it.key }
        )
        val isFlush = h.map { it.suit }.toSet().size == 1
        val rs = h.map { it.rank }.distinct().sorted()
        val wheel = rs == listOf(2, 3, 4, 5, 14)
        val isStraight = (rs.size == 5 && rs[4] - rs[0] == 4) || wheel
        return when {
            isStraight && isFlush -> "СТРИТ-ФЛЕШ"
            groups[0].value == 4 -> "КАРЕ"
            groups[0].value == 3 && groups.size > 1 && groups[1].value == 2 -> "ФУЛЛ-ХАУС"
            isFlush -> "ФЛЕШ"
            isStraight -> "СТРИТ"
            groups[0].value == 3 -> "СЕТ"
            groups[0].value == 2 && groups.size > 1 && groups[1].value == 2 -> "ДВЕ ПАРЫ"
            groups[0].value == 2 -> "ПАРА"
            else -> "СТАРШАЯ КАРТА"
        }
    }
}

object Baccarat {
    fun cardValue(cd: Card): Int = when {
        cd.rank == 14 -> 1
        cd.rank >= 10 -> 0
        else -> cd.rank
    }

    fun total(h: List<Card>): Int {
        var t = 0
        for (cd in h) t += cardValue(cd)
        return t % 10
    }

    fun bankerDraws(bankerTotal: Int, playerThird: Card?, playerDrew: Boolean): Boolean {
        if (!playerDrew) return bankerTotal <= 5
        val p3 = cardValue(playerThird!!)
        return when {
            bankerTotal <= 2 -> true
            bankerTotal == 3 -> p3 != 8
            bankerTotal == 4 -> p3 in 2..7
            bankerTotal == 5 -> p3 in 4..7
            bankerTotal == 6 -> p3 in 6..7
            else -> false
        }
    }
}

object VideoPoker {
    fun payoutMultiplier(h: List<Card>): Int {
        val cnt = HashMap<Int, Int>()
        for (cd in h) cnt[cd.rank] = (cnt[cd.rank] ?: 0) + 1
        val groups = cnt.values.sortedDescending()
        val isFlush = h.map { it.suit }.toSet().size == 1
        val rs = h.map { it.rank }.distinct().sorted()
        val wheel = rs == listOf(2, 3, 4, 5, 14)
        val isStraight = (rs.size == 5 && rs[4] - rs[0] == 4) || wheel
        val royal = isStraight && isFlush && rs == listOf(10, 11, 12, 13, 14)
        return when {
            royal -> 250
            isStraight && isFlush -> 50
            groups[0] == 4 -> 25
            groups[0] == 3 && groups[1] == 2 -> 9
            isFlush -> 7
            isStraight -> 5
            groups[0] == 3 -> 4
            groups[0] == 2 && groups[1] == 2 -> 3
            groups[0] == 2 && highPair(cnt) -> 2
            else -> 0
        }
    }

    private fun highPair(cnt: HashMap<Int, Int>): Boolean =
        (cnt[11] ?: 0) >= 2 || (cnt[12] ?: 0) >= 2 || (cnt[13] ?: 0) >= 2 || (cnt[14] ?: 0) >= 2

    fun name(mult: Int): String = when (mult) {
        250 -> "РОЯЛ-ФЛЕШ"
        50 -> "СТРИТ-ФЛЕШ"
        25 -> "КАРЕ"
        9 -> "ФУЛЛ-ХАУС"
        7 -> "ФЛЕШ"
        5 -> "СТРИТ"
        4 -> "СЕТ"
        3 -> "ДВЕ ПАРЫ"
        2 -> "ПАРА J+"
        else -> "НЕТ ВЫИГРЫША"
    }
}

object Roulette {
    val ORDER = intArrayOf(
        0, 32, 15, 19, 4, 21, 2, 25, 17, 34, 6, 27, 13, 36, 11, 30, 8, 23, 10,
        5, 24, 16, 33, 1, 20, 14, 31, 9, 22, 18, 29, 7, 28, 12, 35, 3, 26
    )
    val REDS = setOf(1, 3, 5, 7, 9, 12, 14, 16, 18, 19, 21, 23, 25, 27, 30, 32, 34, 36)

    fun colorOf(n: Int): Int = when {
        n == 0 -> UIC.GREEN
        n in REDS -> UIC.RED
        else -> UIC.DARK
    }

    fun payout(n: Int, type: String, amt: Long): Long = when (type) {
        "red" -> if (n in REDS) amt * 2 else 0
        "black" -> if (n != 0 && n !in REDS) amt * 2 else 0
        "even" -> if (n != 0 && n % 2 == 0) amt * 2 else 0
        "odd" -> if (n % 2 == 1) amt * 2 else 0
        "low" -> if (n in 1..18) amt * 2 else 0
        "high" -> if (n in 19..36) amt * 2 else 0
        "d1" -> if (n in 1..12) amt * 3 else 0
        "d2" -> if (n in 13..24) amt * 3 else 0
        "d3" -> if (n in 25..36) amt * 3 else 0
        else -> if (type.length > 1 && type.substring(1).toIntOrNull() == n) amt * 36 else 0
    }
}
