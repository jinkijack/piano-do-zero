package app.pianodozero.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** O que o microfone entendeu. [frame] é a amostra em que o som começou. */
sealed interface Heard {
    val frame: Long
    data class Key(val midi: Int, val db: Double, override val frame: Long) : Heard
    /** Houve um som forte que não parece uma nota de piano. */
    data class Noise(override val frame: Long) : Heard
}

/**
 * Escuta o piano. Percebe o ataque de cada nota, tira do som o que já vinha soando e explica o resto
 * como soma de teclas (NMF com modelos harmônicos fixos).
 *
 * O app sabe quais notas espera ([expected]); acordes são *conferidos*, não adivinhados.
 */
class Detector(val rate: Int = 22050) {
    /** Teclas que a música pede agora. */
    @Volatile var expected: Set<Int> = emptySet()
    /** De 0 (só sons fortes) a 1 (até os fracos). */
    @Volatile var sensitivity = 0.5f
    /** Para gravações: devolve todas as teclas de cada ataque, sem saber o que esperar. */
    var everything = false
    /** Volume atual, para o medidor da tela, de 0 a 1. */
    @Volatile var level = 0f
        private set

    private val ring = FloatArray(1 shl 15)
    private var written = 0L
    private var muteUntil = 0L

    private val onsetFft = Fft(1024)
    private val onsetTop = (4800.0 * 1024 / rate).toInt()
    private val onsetLow = (60.0 * 1024 / rate).toInt()
    private val now = FloatArray(onsetTop)
    private val old = FloatArray(onsetTop)
    private val fluxes = FloatArray(24)
    private var fluxAt = 0
    private var previousFlux = 0f
    private var rising = 0f
    private var nextHop = 1024L
    private var lastOnset = Long.MIN_VALUE / 2

    private class Attack(val at: Long, val previous: Long) { val done = HashSet<Int>(); var fast = false }
    private val attacks = ArrayDeque<Attack>()
    private val short = Model(2048, 57, HIGHEST)
    private val long = Model(4096, LOWEST, HIGHEST)

    /** Ignora o que for ouvido até [frames] amostras a partir de agora (o app está tocando). */
    fun mute(frames: Int) { muteUntil = max(muteUntil, written + frames); attacks.clear() }

    fun reset() { attacks.clear(); lastOnset = Long.MIN_VALUE / 2 }

    fun process(samples: FloatArray, count: Int = samples.size, emit: (Heard) -> Unit) {
        for (i in 0 until count) {
            ring[(written % ring.size).toInt()] = samples[i]
            written++
            if (written == nextHop) { nextHop += HOP; hop(emit) }
        }
    }

    private fun hop(emit: (Heard) -> Unit) {
        findOnset()
        while (attacks.isNotEmpty()) {
            val a = attacks.first()
            if (!a.fast && written >= a.at + SKIP + short.size) { a.fast = true; listen(a, short, false, emit) }
            if (written < a.at + SKIP + long.size) break
            attacks.removeFirst()
            listen(a, long, true, emit)
        }
    }

    private fun findOnset() {
        onsetFft.magnitudes(ring, written - 1024, now)
        var energy = 0f
        var flux = 0f
        for (k in onsetLow until onsetTop) {
            energy += now[k] * now[k]
            val c = sqrt(now[k])
            // Compara com o máximo dos vizinhos, para vibração e batimento não parecerem ataque.
            var before = old[k]
            if (k > 0) before = max(before, old[k - 1])
            if (k + 1 < onsetTop) before = max(before, old[k + 1])
            if (c > before) flux += c - before
        }
        for (k in 0 until onsetTop) old[k] = sqrt(now[k])
        val rms = sqrt(energy)
        level = max(level * 0.86f, ((20 * log10(rms + 1e-6f) + 62) / 50).coerceIn(0f, 1f))
        val warm = written > rate / 5 // no começo ainda não há com o que comparar
        val median = fluxes.sortedArray()[fluxes.size / 2]
        fluxes[fluxAt] = flux
        fluxAt = (fluxAt + 1) % fluxes.size
        val floor = 0.65f - 0.5f * sensitivity
        val threshold = floor + 2.2f * median
        val gate = 10f.pow(-2.6f - 0.9f * sensitivity)
        // Pico do fluxo: o anterior subiu acima do limite e agora desceu.
        if (warm && previousFlux > threshold && flux <= previousFlux && previousFlux >= rising && rms > gate) {
            val at = written - HOP - 512
            if (at - lastOnset > MIN_GAP && written > muteUntil) {
                attacks += Attack(at, lastOnset)
                lastOnset = at
            }
        }
        rising = previousFlux
        previousFlux = flux
    }

    private fun listen(a: Attack, model: Model, last: Boolean, emit: (Heard) -> Unit) {
        val want = expected
        if (!last && want.none { it >= model.low + 3 }) return
        // Se outra nota entrou no meio da janela, ela será vista na sua própria vez.
        val clean = attacks.none { it !== a && it.at < a.at + SKIP + model.size * 0.6 }
        val r = model.analyze(ring, a.at)
        if (r.power < 1e-5f) return
        val db = 20 * log10(r.power.toDouble())
        val top = r.gain.indices.maxBy { r.gain[it] }
        val best = r.gain[top]
        val tonal = r.explained
        if (everything) {
            if (last && tonal > 0.4f) polyphony(r, model).forEach { emit(Heard.Key(it, db, a.at)) }
            return
        }
        val hits = want.filter { it !in a.done && it in model.low..model.high }.filter { m ->
            val g = r.gain[m - model.low]
            val rivals = want.maxOf { r.gain.getOrElse(it - model.low) { 0f } }
            // Notas agudas têm poucos harmônicos e somem perto de uma grave.
            val above = ((m - model.low - top) / 24f).coerceIn(0f, 1f)
            var need = if (last) 0.19f - 0.10f * above else 0.42f - 0.12f * above
            // Oitavas dividem os mesmos harmônicos: se a outra é a mais forte e não foi pedida, foi ela que tocou.
            if (abs(m - model.low - top) == 12) need = if (top + model.low in want) 0.07f else 0.6f
            g >= need * max(best, rivals) && tonal > 0.35f && !shadow(m, want, r, model)
        }
        // A janela curta só confirma quando o som mais forte é mesmo o esperado.
        if (!last && (top + model.low) !in want) return
        for (m in hits.sorted()) { a.done += m; emit(Heard.Key(m, db, a.at)) }
        if (!last || a.done.isNotEmpty() || !clean) return
        if (tonal > 0.45f && best > 0.16f) emit(Heard.Key(top + model.low, db, a.at)) else emit(Heard.Noise(a.at))
    }

    /** Da mais forte para a mais fraca, sem as que parecem harmônicos das já aceitas. */
    private fun polyphony(r: Reading, model: Model): List<Int> {
        val best = r.gain.max()
        val out = mutableListOf<Int>()
        for (i in r.gain.indices.sortedByDescending { r.gain[it] }) {
            val g = r.gain[i]
            if (g < 0.16f * best || g < 0.05f || out.size == 6) break
            val m = i + model.low
            if (out.any { abs(it - m) == 1 && g < 0.4f * r.gain[it - model.low] }) continue
            if (out.any { m - it in HARMONICS && g < 0.3f * r.gain[it - model.low] }) continue
            out += m
        }
        return out
    }

    /** Uma nota esperada pode aparecer só como harmônico de outra mais grave. Exige mais força nesse caso. */
    private fun shadow(m: Int, want: Set<Int>, r: Reading, model: Model): Boolean {
        val g = r.gain[m - model.low]
        for (d in HARMONICS) {
            if (m - d in want) continue
            val under = r.gain.getOrElse(m - d - model.low) { 0f }
            if (under * 0.12f > g) return true
        }
        return false
    }

    private class Reading(val gain: FloatArray, val explained: Float, val power: Float)

    /** Modelos de som de cada tecla para uma janela de [size] amostras. */
    private inner class Model(val size: Int, val low: Int, val high: Int) {
        private val fft = Fft(size)
        private val from = (45.0 * size / rate).toInt()
        private val bins = (4800.0 * size / rate).toInt() - from
        private val keys = high - low + 1
        private val w = Array(keys * SLOPES.size) { template(low + it / SLOPES.size, SLOPES[it % SLOPES.size]) }
        // Faixa de bins em que cada modelo tem energia, para pular os zeros.
        private val first = IntArray(w.size) { t -> w[t].indexOfFirst { it > 1e-4f }.coerceAtLeast(0) }
        private val post = FloatArray(from + bins)
        private val pre = FloatArray(from + bins)
        private val x = FloatArray(bins)
        private val y = FloatArray(bins)
        private val h = FloatArray(w.size)

        private fun template(midi: Int, slope: Double): FloatArray {
            val f0 = 440 * 2.0.pow((midi - 69) / 12.0)
            val b = 2.2e-4 * 2.0.pow((midi - 55) / 14.0) // corda real: harmônicos um pouco mais altos
            val amp = DoubleArray(bins)
            for (n in 1..40) {
                val f = n * f0 * sqrt(1 + b * n * n) / sqrt(1 + b)
                if (f > 4800) break
                // Em notas graves a fundamental quase não aparece num celular.
                val bass = 1 / (1 + (110 / f).pow(3))
                val a = Math.exp(-slope * (n - 1)) * bass * (if (n > 6) 0.8 else 1.0)
                val c = f * size / rate - from
                for (k in max(0, (c - 3).toInt())..minOf(bins - 1, (c + 4).toInt())) amp[k] = max(amp[k], a * hann(k - c))
            }
            val out = FloatArray(bins) { amp[it].pow(COMPRESS).toFloat() }
            val sum = out.sum()
            for (k in out.indices) out[k] /= max(sum, 1e-6f)
            return out
        }

        private fun hann(d: Double): Double {
            if (abs(d) < 1e-6) return 1.0
            if (abs(abs(d) - 1) < 1e-6) return 0.5
            return abs(sin(PI * d) / (PI * d) / (1 - d * d))
        }

        fun analyze(ring: FloatArray, at: Long): Reading {
            fft.magnitudes(ring, at + SKIP, post)
            fft.magnitudes(ring, at - size - 128, pre)
            var power = 0f
            var total = 0f
            var peak = 0f
            for (k in 0 until bins) {
                val p = post[from + k]
                power += p * p
                // O que já soava, com folga de um bin para os lados.
                val b = max(pre[from + k], 0.7f * max(pre[from + k - 1], pre.getOrElse(from + k + 1) { 0f }))
                x[k] = max(0f, p - b)
                peak = max(peak, x[k])
            }
            // Bem abaixo do pico só sobra chiado da sala.
            for (k in 0 until bins) {
                x[k] = if (x[k] < peak * 0.012f) 0f else x[k].toDouble().pow(COMPRESS).toFloat()
                total += x[k]
            }
            if (total < 1e-6f) return Reading(FloatArray(keys), 0f, 0f)
            // Fundo: um pouco de ruído espalhado não deve virar nota.
            val floor = total / bins * 0.35f
            java.util.Arrays.fill(h, total / h.size)
            repeat(ITERATIONS) {
                java.util.Arrays.fill(y, floor)
                for (t in w.indices) { val g = h[t]; if (g > 1e-7f) { val wt = w[t]; for (k in first[t] until bins) y[k] += g * wt[k] } }
                for (k in 0 until bins) y[k] = x[k] / y[k]
                for (t in w.indices) {
                    if (h[t] <= 1e-7f) continue
                    var s = 0f
                    val wt = w[t]
                    for (k in first[t] until bins) s += wt[k] * y[k]
                    // Expoente um pouco acima de 1 favorece explicar com poucas teclas.
                    h[t] *= s.toDouble().pow(1.12).toFloat()
                }
            }
            java.util.Arrays.fill(y, 0f)
            for (t in w.indices) { val g = h[t]; if (g > 1e-7f) { val wt = w[t]; for (k in first[t] until bins) y[k] += g * wt[k] } }
            var fit = 0f
            for (k in 0 until bins) fit += minOf(x[k], y[k])
            val gain = FloatArray(keys)
            for (t in w.indices) gain[t / SLOPES.size] += h[t] / total
            return Reading(gain, fit / total, sqrt(power))
        }
    }

    companion object {
        const val HOP = 256
        /** Pula o barulho do martelo. */
        private const val SKIP = 160
        private const val MIN_GAP = 1100L
        private const val COMPRESS = 0.6
        private const val ITERATIONS = 40
        private val HARMONICS = intArrayOf(12, 19, 24, 28, 31, 36)
        private val SLOPES = doubleArrayOf(0.25, 0.7, 1.6)
    }
}
