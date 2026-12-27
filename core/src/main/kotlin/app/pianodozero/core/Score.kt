package app.pianodozero.core

enum class Hand { RIGHT, LEFT }

/** Tempo e duração em batidas (semínimas). [loud] só existe nas lições de dinâmica. */
data class Note(
    val midi: Int,
    val start: Double,
    val length: Double,
    val finger: Int? = null,
    val hand: Hand = Hand.RIGHT,
    val loud: Boolean? = null,
) {
    val end get() = start + length
}

/**
 * [beatsPerBar] em semínimas (3/8 = 1,5). [pickup] é o tamanho do compasso incompleto do início.
 */
class Score(
    notes: List<Note>,
    val bpm: Double,
    val beatsPerBar: Double = 4.0,
    val pickup: Double = 0.0,
) {
    val notes: List<Note> = notes.sortedWith(compareBy({ it.start }, { it.midi }))
    val length: Double = this.notes.maxOfOrNull { it.end } ?: 0.0
    val hands: Set<Hand> = this.notes.mapTo(mutableSetOf()) { it.hand }

    /** Se as pretas ficam melhor escritas com bemol, pelo tom que mais combina com a música. */
    val flats: Boolean by lazy {
        val weight = DoubleArray(12)
        for (n in this.notes) weight[pitchClass(n.midi)] += minOf(n.length, 2.0)
        // Tons de 5 bemóis a 5 sustenidos; vence o que contém mais da música (empate: menos acidentes).
        val best = (-5..5).maxBy { k ->
            val scale = intArrayOf(0, 2, 4, 5, 7, 9, 11).map { Math.floorMod(it + k * 7, 12) }
            scale.sumOf { weight[it] } - 0.001 * Math.abs(k)
        }
        best < 0
    }

    /** Início do compasso [n]; o compasso 1 é o primeiro completo. */
    fun barStart(n: Int) = pickup + (n - 1) * beatsPerBar
    fun barAt(beat: Double) = Math.floor((beat - pickup) / beatsPerBar + 1e-6).toInt() + 1
    val bars: Int get() = maxOf(1, barAt(length - 1e-3))

    fun only(hand: Hand?) = if (hand == null) this else copy(notes.filter { it.hand == hand })
    fun take(beats: Double) = copy(notes.filter { it.start < beats - 1e-6 })

    /** Um trecho entre dois tempos, trazido para o início. Mantém os compassos alinhados. */
    fun slice(from: Double, to: Double) =
        copy(notes.filter { it.start >= from - 1e-6 && it.start < to - 1e-6 }.map { it.copy(start = it.start - from) }, pickup = 0.0)

    fun copy(notes: List<Note> = this.notes, bpm: Double = this.bpm, beatsPerBar: Double = this.beatsPerBar, pickup: Double = this.pickup) =
        Score(notes, bpm, beatsPerBar, pickup)

    /** Faixa de teclas, de Dó a Dó, que cobre a música inteira. */
    fun keyRange(minWhites: Int = 15): IntRange {
        if (notes.isEmpty()) return 48..72
        var lo = notes.minOf { it.midi } / 12 * 12
        var hi = (notes.maxOf { it.midi } + 11) / 12 * 12
        while (whiteIndex(hi) - whiteIndex(lo) + 1 < minWhites) {
            if (lo >= MIDDLE_C) lo -= 12 else hi += 12
        }
        return maxOf(lo, LOWEST)..minOf(hi, HIGHEST)
    }
}

/**
 * Escreve música em texto: `E4 F4/2 C4+E4+G4/4=1,3,5 r/1`.
 * Depois da barra vem a duração (1 se faltar) e depois do igual, os dedos.
 */
fun line(text: String, hand: Hand = Hand.RIGHT, from: Double = 0.0): List<Note> {
    var t = from
    val out = mutableListOf<Note>()
    for (token in text.trim().split(Regex("\\s+"))) {
        val (head, fingers) = token.split("=").let { it[0] to it.getOrNull(1)?.split(",")?.map(String::toInt) }
        val (names, dur) = head.split("/").let { it[0] to (it.getOrNull(1)?.toDouble() ?: 1.0) }
        val soft = names.startsWith("p:")
        val strong = names.startsWith("f:")
        val body = if (soft || strong) names.drop(2) else names
        if (body != "r") body.split("+").forEachIndexed { i, n ->
            out += Note(parseNote(n), t, dur, fingers?.getOrNull(i), hand, if (strong) true else if (soft) false else null)
        }
        t += dur
    }
    return out
}

/** Repete [text] [times] vezes. */
fun twice(text: String) = "$text $text"

fun parseNote(s: String): Int {
    val base = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11).getValue(s[0])
    val alter = when (s[1]) { '#' -> 1; 'b' -> -1; else -> 0 }
    return 12 * (s.drop(if (alter == 0) 1 else 2).toInt() + 1) + base + alter
}

/**
 * Monta uma versão mais fácil: na direita fica só a nota mais aguda de cada momento e, na esquerda,
 * a mais grave de cada [bassEvery] batidas. Com [bassEvery] nulo, fica só a melodia.
 */
fun simplify(score: Score, bassEvery: Double?, keepRight: Boolean = false): Score {
    val right = score.notes.filter { it.hand == Hand.RIGHT }
    val lead = right.ifEmpty { score.notes }
    val melody = if (keepRight) lead else lead.groupBy { Math.round(it.start * 24) }.values.map { g -> g.maxBy { it.midi } }
        .sortedBy { it.start }
        .let { m -> m.mapIndexed { i, n -> m.getOrNull(i + 1)?.let { n.copy(length = minOf(n.length, it.start - n.start)) } ?: n } }
        .filter { it.length > 0.05 }
    val bass = if (bassEvery == null || right.isEmpty()) emptyList() else
        score.notes.filter { it.hand == Hand.LEFT }
            .groupBy { Math.floor((it.start - score.pickup) / bassEvery + 1e-6) }
            .values.map { g ->
                val low = g.minBy { it.midi }
                val slot = Math.floor((low.start - score.pickup) / bassEvery + 1e-6) * bassEvery + score.pickup
                low.copy(length = maxOf(0.25, slot + bassEvery - low.start), finger = null)
            }
    return score.copy(melody.map { it.copy(hand = Hand.RIGHT) } + bass)
}
