package app.pianodozero.core

import kotlin.math.abs

/**
 * Escolhe dedos para as notas que não têm: em cada momento testa todas as combinações possíveis e
 * fica com o caminho em que a mão se mexe menos.
 */
fun withFingers(score: Score): Score {
    val done = Hand.entries.flatMap { hand -> fingerHand(score.notes.filter { it.hand == hand }, hand) }
    return score.copy(done)
}

private val COMBOS: List<List<List<Int>>> = (0..5).map { n ->
    (0 until 32).filter { Integer.bitCount(it) == n }.map { bits -> (1..5).filter { bits shr (it - 1) and 1 == 1 } }
}

/** Posição da tecla, em larguras de tecla branca, crescendo do polegar para o mindinho. */
private fun place(midi: Int, hand: Hand): Double {
    val p = whiteIndex(midi) + if (isBlack(midi)) 0.5 else 0.0
    return if (hand == Hand.RIGHT) p else -p
}

private fun fingerHand(notes: List<Note>, hand: Hand): List<Note> {
    if (notes.isEmpty() || notes.all { it.finger != null }) return notes
    val groups = notes.groupBy { Math.round(it.start * 24) }.toSortedMap().values.map { g -> g.sortedBy { place(it.midi, hand) } }
    class Option(val fingers: List<Int>, val center: Double, var cost: Double, var from: Option? = null)

    fun options(g: List<Note>): List<Option> {
        val top = g.take(5)
        return COMBOS[top.size].map { f ->
            var cost = 0.0
            top.forEachIndexed { i, n ->
                if (n.finger != null && n.finger != f[i]) cost += 50
                if (isBlack(n.midi) && f[i] == 1) cost += 0.8
                if (isBlack(n.midi) && f[i] == 5) cost += 0.4
                if (f[i] == 4) cost += 0.15
                if (i > 0) {
                    val wide = place(n.midi, hand) - place(top[i - 1].midi, hand)
                    cost += abs(wide - (f[i] - f[i - 1])) * 0.5
                }
            }
            Option(f, top.mapIndexed { i, n -> place(n.midi, hand) - (f[i] - 3) }.average(), cost)
        }
    }

    var layer = options(groups[0])
    val last = mutableListOf(layer)
    for (k in 1 until groups.size) {
        val rest = groups[k][0].start - groups[k - 1].maxOf { it.end } > 0.9
        val a = groups[k - 1]
        val b = groups[k]
        val next = options(b)
        for (o in next) {
            var best = Double.MAX_VALUE
            for (p in layer) {
                val moved = abs(o.center - p.center)
                var c = if (rest) moved * 0.2 else moved
                if (a.size == 1 && b.size == 1) {
                    val step = place(b[0].midi, hand) - place(a[0].midi, hand)
                    val f1 = p.fingers[0]
                    val f2 = o.fingers[0]
                    if (f1 == f2 && step != 0.0) c += 2.5
                    // Passagem do polegar por baixo e dos dedos 2 a 4 por cima dele.
                    val under = f2 == 1 && f1 in 2..4 && step in 0.4..2.1
                    val over = f1 == 1 && f2 in 2..4 && step in -2.1..-0.4
                    if (under || over) c = minOf(c, 1.6)
                    else if ((step > 0 && f2 < f1) || (step < 0 && f2 > f1)) c += 1.5
                }
                if (p.cost + c < best) { best = p.cost + c; o.from = p }
            }
            o.cost += best
        }
        layer = next
        last += next
    }
    var o: Option? = layer.minBy { it.cost }
    val chosen = ArrayDeque<Option>()
    while (o != null) { chosen.addFirst(o); o = o.from }
    return groups.flatMapIndexed { k, g -> g.mapIndexed { i, n -> n.copy(finger = n.finger ?: chosen[k].fingers.getOrNull(i)) } }
}
