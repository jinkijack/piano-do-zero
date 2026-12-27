package app.pianodozero.core

import java.util.Random
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertTrue

/** Usa gravações de um piano de verdade (Salamander Grand, CC BY 3.0). */
class DetectorTest {
    private val rate = 22050
    private val cache = HashMap<String, FloatArray>()

    private fun raw(midi: Int, v: Int) = cache.getOrPut("$midi $v") {
        val b = javaClass.getResourceAsStream("/piano/${midi}_v$v.raw")!!.readBytes()
        FloatArray(b.size / 2) { ((b[2 * it].toInt() and 255) or (b[2 * it + 1].toInt() shl 8)) / 32768f }
    }

    private fun tone(midi: Int, v: Int): FloatArray {
        val base = (24..96 step 3).minBy { Math.abs(it - midi) }
        val s = raw(base, v)
        val step = 2.0.pow((midi - base) / 12.0)
        return FloatArray(((s.size - 2) / step).toInt()) { val p = it * step; val i = p.toInt(); s[i] + (s[i + 1] - s[i]) * (p - i).toFloat() }
    }

    private class Played(val midis: List<Int>, val at: Double)

    private fun mix(notes: List<Played>, v: Int = 8, seconds: Double = notes.last().at + 1.2, noise: Float = 0.0015f, gain: Float = 0.6f): FloatArray {
        val r = Random(5)
        val out = FloatArray((seconds * rate).toInt()) { (r.nextGaussian() * noise).toFloat() }
        for (n in notes) for (m in n.midis) {
            val t = tone(m, v)
            val at = (n.at * rate).toInt()
            // Bater de novo na mesma tecla abafa o som anterior dela.
            val again = notes.firstOrNull { it.at > n.at && m in it.midis }?.let { ((it.at - n.at) * rate).toInt() } ?: Int.MAX_VALUE
            for (i in t.indices) if (at + i < out.size) out[at + i] += t[i] * gain * (if (i < again) 1f else Math.exp(-(i - again) / 200.0).toFloat())
        }
        return out
    }

    private fun hear(x: FloatArray, want: Set<Int> = emptySet(), each: (Detector, Heard) -> Unit = { _, _ -> }): List<Pair<Heard, Double>> {
        val d = Detector(rate)
        d.expected = want
        val out = mutableListOf<Pair<Heard, Double>>()
        val b = FloatArray(441)
        for (i in 0 until x.size / 441) {
            x.copyInto(b, 0, i * 441, (i + 1) * 441)
            d.process(b) { h -> out += h to (i + 1) * 441.0 / rate; each(d, h) }
        }
        return out
    }

    private fun keys(l: List<Pair<Heard, Double>>) = l.mapNotNull { (it.first as? Heard.Key)?.midi }

    private fun report(name: String, ok: Int, all: Int, least: Double, bad: List<String> = emptyList()) {
        println("$name: $ok/$all ${bad.take(14)}")
        assertTrue(ok >= least * all, "$name: $ok de $all")
    }

    @Test fun `nota solta sem saber o que esperar`() {
        var ok = 0; var all = 0; val bad = mutableListOf<String>()
        for (v in listOf(4, 8, 12)) for (m in 40..90) {
            val k = keys(hear(mix(listOf(Played(listOf(m), 0.5)), v)))
            all++
            if (k == listOf(m)) ok++ else bad += "$m/$v:${hear(mix(listOf(Played(listOf(m), 0.5)), v)).map { (it.first as? Heard.Key)?.midi to it.second }}"
        }
        report("nota solta", ok, all, 0.93, bad)
    }

    @Test fun `nota certa e confirmada depressa`() {
        var ok = 0; var all = 0; val bad = mutableListOf<String>(); val lat = mutableListOf<Double>()
        for (v in listOf(4, 8, 12)) for (m in 40..90) {
            val h = hear(mix(listOf(Played(listOf(m), 0.5)), v), setOf(m))
            all++
            if (keys(h) == listOf(m)) { ok++; if (m >= 60) lat += h.first { it.first is Heard.Key }.second - 0.5 } else bad += "$m/$v:${h.map { (it.first as? Heard.Key)?.midi to it.second }}"
        }
        println("demora média a partir do Dó central: ${(lat.average() * 1000).toInt()} ms")
        report("nota esperada", ok, all, 0.97, bad)
        assertTrue(lat.average() < 0.17)
    }

    @Test fun `tecla vizinha nao passa por certa`() {
        var ok = 0; var all = 0; val bad = mutableListOf<String>()
        for (m in 43..86) for (d in listOf(-2, -1, 1, 2, 5, 7, 12, -12)) {
            val k = keys(hear(mix(listOf(Played(listOf(m), 0.5)))  , setOf(m + d)))
            all++
            if (m + d !in k) ok++ else bad += "$m por ${m + d}"
        }
        report("vizinha recusada", ok, all, 0.96, bad)
    }

    @Test fun `melodia seguida com notas soando por cima`() {
        val tune = listOf(64, 64, 65, 67, 67, 65, 64, 62, 60, 60, 62, 64, 64, 62, 62)
        for (gap in listOf(0.6, 0.35, 0.22)) {
            var i = 0
            val d0 = hear(mix(tune.mapIndexed { n, m -> Played(listOf(m), 0.5 + n * gap) }), setOf(tune[0])) { d, h ->
                if (h is Heard.Key && i < tune.size && h.midi == tune[i]) { i++; d.expected = setOfNotNull(tune.getOrNull(i)) }
            }
            println("melodia a cada $gap s: $i/${tune.size} ${keys(d0)}")
            // Abaixo de 0,3 s entre notas a repetição da mesma tecla ainda pode escapar.
            if (gap > 0.3) assertTrue(i >= tune.size - 1)
        }
    }

    @Test fun `acordes conferidos`() {
        val shapes = listOf(listOf(0, 4, 7), listOf(0, 3, 7), listOf(0, 7), listOf(0, 4), listOf(0, 5, 9), listOf(0, 12))
        var ok = 0; var all = 0; var no = 0; var wrong = 0; val bad = mutableListOf<String>(); val pass = mutableListOf<String>()
        for (root in 48..76 step 2) for (s in shapes) {
            val c = s.map { root + it }
            val k = keys(hear(mix(listOf(Played(c, 0.5)), gain = 0.4f), c.toSet())).toSet()
            all++
            if (k == c.toSet()) ok++ else bad += "$c:$k"
            // Falta a nota de cima: não pode ser aceita.
            wrong++
            val part = keys(hear(mix(listOf(Played(c.dropLast(1), 0.5)), gain = 0.4f), c.toSet()))
            if (c.last() !in part) no++ else pass += "$c"
        }
        report("acorde completo", ok, all, 0.88, bad)
        report("acorde incompleto recusado", no, wrong, 0.7, pass)
    }

    @Test fun `duas maos juntas`() {
        var ok = 0; var all = 0; var no = 0; val bad = mutableListOf<String>(); val pass = mutableListOf<String>()
        for (l in listOf(36, 41, 43, 45, 48, 52)) for (r in listOf(60, 62, 64, 67, 71, 74, 76, 79)) {
            val c = setOf(l, r); all++
            val k = keys(hear(mix(listOf(Played(c.toList(), 0.5)), gain = 0.4f), c)).toSet()
            if (k == c) ok++ else bad += "$c:$k"
            if (r !in keys(hear(mix(listOf(Played(listOf(l), 0.5)), gain = 0.4f), c))) no++ else pass += "$c"
        }
        report("duas mãos", ok, all, 0.85, bad)
        report("só a esquerda, direita recusada", no, all, 0.85, pass)
    }

    @Test fun `silencio e ruido nao viram nota`() {
        val r = Random(2)
        val hum = FloatArray(rate * 4) { (r.nextGaussian() * 0.01).toFloat() }
        val claps = FloatArray(rate * 4) { i -> val t = i % (rate / 2); (r.nextGaussian() * 0.3 * Math.exp(-t / 300.0) + r.nextGaussian() * 0.001).toFloat() }
        val a = keys(hear(hum)).size; val b = hear(claps)
        println("chiado: $a notas; palmas: ${keys(b).size} notas, ${b.count { it.first is Heard.Noise }} ruídos")
        assertTrue(a <= 1); assertTrue(keys(b).size <= 2)
    }

    @Test fun `metronomo do app nao atrapalha`() {
        val m = Mixer(44100)
        val out = FloatArray(44100 * 3)
        m.play(Score(line("r/8"), 120.0).copy(notes = listOf(Note(60, 0.0, 8.0))), 120.0, 0.0, audible = false, clicks = true)
        m.render(out)
        val half = FloatArray(out.size / 2) { (out[2 * it] + out[2 * it + 1]) / 2 }
        assertTrue(half.any { it != 0f })
        assertTrue(keys(hear(half)).isEmpty())
    }

    /** Toca a partitura com as gravações reais e lê de volta. */
    @Test fun `gravacao vira notas`() {
        for ((name, score) in listOf("Ode, melodia" to SONGS[0].simplified(null), "Ode, duas mãos" to SONGS[0].complete(null).take(32.0), "Largo" to SONGS[2].complete(null).take(32.0))) {
            val beat = 60 / score.bpm
            val audio = mix(score.notes.groupBy { it.start }.toSortedMap().map { (t, g) -> Played(g.map { it.midi }, 0.6 + t * beat) }, gain = 0.35f)
            val t = Transcriber(rate); t.feed(audio)
            val got = t.finish()!!
            val want = score.notes.map { it.midi to it.start }.toSet()
            val have = got.notes.map { it.midi to it.start * score.bpm / got.bpm }
            val hit = want.count { (m, s) -> have.any { it.first == m && Math.abs(it.second - s) < 0.3 } }
            println("$name: andamento ${got.bpm} (era ${score.bpm}), achou $hit de ${want.size}, ${have.size - hit} a mais")
            assertTrue(hit > want.size * 0.7, name)
        }
        assertTrue(Transcriber().finish() == null)
    }
}
