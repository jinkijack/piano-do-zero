package app.pianodozero.core

enum class Mode { LISTEN, WAIT, RHYTHM }
enum class NoteState { PENDING, HIT, MISSED }

sealed interface PressResult {
    data class Hit(val note: Int, val firstTry: Boolean, val offset: Double) : PressResult
    /** [target] é a nota esperada mais próxima da que foi tocada. */
    data class Wrong(val played: Int, val target: Int, val early: Boolean) : PressResult
    data object Ignored : PressResult
}

data class Confusion(val expected: Int, val played: Int)

data class Result(
    val total: Int,
    val hits: Int,
    val firstTry: Int,
    /** Média de adiantamento (negativo) ou atraso (positivo), em batidas. */
    val drift: Double,
    val confusions: Map<Confusion, Int>,
    /** Compassos com mais erros, em batidas, para treinar à parte. */
    val hardSpot: ClosedFloatingPointRange<Double>?,
    /** Diferença média entre as notas fortes e as suaves, em decibéis. */
    val dynamics: Double?,
) {
    val accuracy get() = if (total == 0) 1.0 else hits.toDouble() / total
}

/**
 * Regras da prática, sem tela nem som.
 * No modo WAIT o relógio é daqui ([tick]). Nos outros, quem manda é o relógio do áudio ([moveTo]).
 */
class Practice(val score: Score, val mode: Mode) {
    val notes = score.notes
    val states = Array(notes.size) { NoteState.PENDING }
    var beat = if (mode == Mode.WAIT) -1.0 else 0.0
        private set
    var done = notes.isEmpty()
        private set
    /** Muda a cada acontecimento, para a tela saber que precisa se redesenhar. */
    var version = 0
        private set

    private val erred = HashSet<Int>()
    private val offsets = mutableListOf<Double>()
    private val confusions = HashMap<Confusion, Int>()
    private val levels = HashMap<Int, Double>()
    private var catchUp = Double.NEGATIVE_INFINITY

    /** Primeira nota ainda não resolvida. */
    var next = 0
        private set

    /** Notas que devem ser tocadas agora, no mesmo instante. */
    fun current(): List<Int> {
        if (next >= notes.size) return emptyList()
        val t = notes[next].start
        return (next until notes.size).takeWhile { notes[it].start - t < SAME }.filter { states[it] == NoteState.PENDING }
    }

    /** O grupo inteiro do momento, com as que já foram tocadas. */
    fun chord(): List<Int> {
        if (next >= notes.size) return emptyList()
        val t = notes[next].start
        return notes.indices.filter { Math.abs(notes[it].start - t) < SAME }
    }

    val waiting get() = mode == Mode.WAIT && next < notes.size && beat >= notes[next].start - 1e-9
    fun hadError(index: Int) = index in erred

    fun tick(beats: Double) {
        if (done || mode != Mode.WAIT) return
        val limit = if (next < notes.size) notes[next].start else score.length
        // Quem toca antes da hora não espera: a música corre até a nota tocada.
        beat = if (catchUp > beat) minOf(catchUp, beat + beats * 8) else minOf(maxOf(beat, limit), beat + beats)
        if (next >= notes.size && beat >= score.length - 1e-9) finish()
    }

    fun moveTo(newBeat: Double) {
        if (done || mode == Mode.WAIT) return
        beat = newBeat
        val tolerance = if (mode == Mode.LISTEN) 0.0 else WINDOW + LATE_GRACE
        for (i in next until notes.size) {
            if (notes[i].start + tolerance > beat) break
            if (states[i] == NoteState.PENDING) {
                states[i] = if (mode == Mode.LISTEN) NoteState.HIT else NoteState.MISSED
                version++
            }
        }
        skipResolved()
        if (beat >= score.length && next >= notes.size) finish()
    }

    /** Volta ou avança para outro ponto; o que vem depois fica por tocar. */
    fun seek(to: Double) {
        beat = to
        done = false
        catchUp = Double.NEGATIVE_INFINITY
        for (i in notes.indices) states[i] = if (notes[i].start < to - 1e-6) NoteState.HIT else NoteState.PENDING
        next = 0
        skipResolved()
        version++
    }

    /**
     * [at] é o momento em que a tecla soou (o microfone percebe com um pequeno atraso).
     * [level] é a força, em decibéis.
     */
    fun press(midi: Int, at: Double = beat, level: Double? = null): PressResult {
        if (done || mode == Mode.LISTEN || next >= notes.size) return PressResult.Ignored
        return if (mode == Mode.WAIT) pressWaiting(midi, level) else pressInTime(midi, at, level)
    }

    /** Desiste do momento atual e segue a música. */
    fun skip() {
        if (done || mode != Mode.WAIT) return
        val open = current()
        if (open.isEmpty()) return
        catchUp = notes[open[0]].start
        open.forEach { states[it] = NoteState.MISSED }
        version++
        skipResolved()
    }

    private fun pressWaiting(midi: Int, level: Double?): PressResult {
        val open = current()
        val i = open.firstOrNull { notes[it].midi == midi }
        if (i == null) {
            if (chord().any { notes[it].midi == midi }) return PressResult.Ignored
            return wrong(midi, open, early = false)
        }
        catchUp = notes[i].start
        return hit(i, 0.0, level)
    }

    private fun pressInTime(midi: Int, at: Double, level: Double?): PressResult {
        if (at < notes[0].start - 1) return PressResult.Ignored // contagem inicial
        val near = (next until notes.size).filter { states[it] == NoteState.PENDING && notes[it].start < at + 2 }
        val i = near.filter { notes[it].midi == midi && Math.abs(notes[it].start - at) <= WINDOW }.minByOrNull { Math.abs(notes[it].start - at) }
        if (i != null) return hit(i, at - notes[i].start, level)
        // Tecla repetida logo depois de um acerto não conta como erro.
        if (notes.indices.any { states[it] == NoteState.HIT && notes[it].midi == midi && at - notes[it].start in 0.0..WINDOW }) return PressResult.Ignored
        if (near.isEmpty()) return PressResult.Ignored
        val t = notes[near.minBy { Math.abs(notes[it].start - at) }].start
        return wrong(midi, near.filter { Math.abs(notes[it].start - t) < SAME }, early = at < t)
    }

    private fun hit(i: Int, offset: Double, level: Double?): PressResult {
        states[i] = NoteState.HIT
        if (mode == Mode.RHYTHM) offsets += offset
        if (level != null) levels[i] = level
        version++
        skipResolved()
        return PressResult.Hit(i, i !in erred, offset)
    }

    private fun wrong(midi: Int, open: List<Int>, early: Boolean): PressResult {
        val target = open.minBy { Math.abs(notes[it].midi - midi) }
        erred += target
        if (notes[target].midi != midi) confusions.merge(Confusion(notes[target].midi, midi), 1, Int::plus)
        version++
        return PressResult.Wrong(midi, target, early)
    }

    private fun skipResolved() {
        while (next < notes.size && states[next] != NoteState.PENDING) next++
    }

    private fun finish() { done = true; version++ }

    fun result(): Result {
        val bad = notes.indices.filter { it in erred || states[it] == NoteState.MISSED }
        val hard = if (bad.isEmpty() || score.bars < 3) null else {
            val bar = bad.groupingBy { score.barAt(notes[it].start) }.eachCount().maxBy { it.value }.key
            val from = maxOf(0.0, score.barStart(bar))
            from..minOf(score.length, score.barStart(bar) + 2 * score.beatsPerBar)
        }
        fun mean(loud: Boolean) = levels.filterKeys { notes[it].loud == loud }.values.let { if (it.isEmpty()) null else it.average() }
        val strong = mean(true)
        val soft = mean(false)
        return Result(
            notes.size, states.count { it == NoteState.HIT },
            notes.indices.count { states[it] == NoteState.HIT && it !in erred },
            if (offsets.isEmpty()) 0.0 else offsets.average(), confusions.toMap(), hard,
            if (strong != null && soft != null) strong - soft else null,
        )
    }

    companion object {
        /** Tolerância no modo RHYTHM, em batidas. */
        const val WINDOW = 0.4
        /** Espera extra antes de dar a nota como perdida, porque o microfone demora a confirmar. */
        const val LATE_GRACE = 0.35
        private const val SAME = 0.02
    }
}
