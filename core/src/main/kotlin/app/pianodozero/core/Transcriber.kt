package app.pianodozero.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Transforma uma gravação de piano em notas. O resultado é aproximado: acordes cheios e
 * passagens rápidas perdem notas.
 */
class Transcriber(private val rate: Int = 22050) {
    private class Found(val midi: Int, val time: Double)

    private val detector = Detector(rate).apply { everything = true; sensitivity = 0.6f }
    private val found = mutableListOf<Found>()
    private var frames = 0L

    fun feed(samples: FloatArray, count: Int = samples.size) {
        frames += count
        detector.process(samples, count) { if (it is Heard.Key) found += Found(it.midi, it.frame.toDouble() / rate) }
    }

    /** Nulo quando não há notas suficientes para uma música. */
    fun finish(): Score? {
        feed(FloatArray(rate / 2))
        if (found.size < 4) return null
        val first = found.minOf { it.time }
        val times = found.map { it.time }.distinct().sorted()
        val bpm = tempo(times)
        val beat = 60 / bpm
        // Encaixa em semicolcheias, corrigindo aos poucos quem não toca como metrônomo.
        var drift = 0.0
        val slot = HashMap<Double, Double>()
        for (t in times) {
            val raw = (t - first - drift) / beat
            val snapped = (raw * 4).roundToInt() / 4.0
            drift += 0.25 * (raw - snapped) * beat
            slot[t] = snapped
        }
        val placed = found.map { it.midi to slot.getValue(it.time) }.distinct()
        val starts = placed.map { it.second }.distinct().sorted()
        val split = splitPoint(placed.map { it.first })
        val notes = placed.map { (m, s) ->
            val hand = if (m < split) Hand.LEFT else Hand.RIGHT
            val next = placed.filter { (n, t) -> t > s && (n < split) == (m < split) }.minOfOrNull { it.second } ?: (starts.last() + 1)
            Note(m, s, (next - s).coerceIn(0.25, 4.0), hand = hand)
        }
        return Score(notes, (bpm * 10).roundToInt() / 10.0)
    }

    /** O andamento em que os ataques caem melhor em divisões de batida, com preferência por ~95. */
    private fun tempo(times: List<Double>): Double {
        val gaps = (1..3).flatMap { d -> times.zip(times.drop(d)).map { (a, b) -> b - a } }.filter { it in 0.08..2.5 }
        if (gaps.isEmpty()) return 90.0
        return generateSequence(60.0) { it + 0.5 }.takeWhile { it <= 160 }.minBy { bpm ->
            val beat = 60 / bpm
            val miss = gaps.sumOf { g ->
                val n = g / beat
                val half = abs(n * 2 - (n * 2).roundToInt()) / 2
                val quarter = abs(n * 4 - (n * 4).roundToInt()) / 4 + 0.06
                val whole = abs(n - n.roundToInt()) - 0.04
                minOf(half, quarter, max(whole, -0.04)) * beat
            } / gaps.size
            miss + 0.012 * abs(Math.log(bpm / 95) / Math.log(2.0)).pow(2)
        }
    }

    /** Separa as mãos no maior vazio perto do Dó central. */
    private fun splitPoint(midis: List<Int>): Int {
        val used = midis.toSortedSet().toList()
        if (used.first() >= 55 || used.last() < 60) return if (used.first() >= 55) 0 else 60
        val gap = used.zipWithNext().filter { (a, b) -> b in 53..67 && a >= 45 }.maxByOrNull { (a, b) -> (b - a) * 10 - abs(b - 60) }
        return gap?.second ?: MIDDLE_C
    }
}
