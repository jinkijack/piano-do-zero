package app.pianodozero

import app.pianodozero.audio.Sound
import app.pianodozero.core.*
import java.io.File
import kotlin.math.pow
import kotlin.test.*

/** Som sem alto-falante, com relógio controlado pelo teste. */
class FakeSound : Sound {
    var now = 0L
    private var at = 0L; private var from = 0.0; private var bpm = 0.0; private var on = false
    var played: Score? = null
    private fun mark(b: Double) { from = b; at = now }
    override fun play(score: Score, bpm: Double, from: Double, audible: Boolean, clicks: Boolean) { played = score; this.bpm = bpm; on = true; mark(from) }
    override fun pause() { mark(beatAt(now)); on = false }
    override fun resume() { mark(beatAt(now)); on = true }
    override fun seek(beat: Double) = mark(beat)
    override fun setBpm(bpm: Double) { mark(beatAt(now)); this.bpm = bpm }
    override fun setClicks(on: Boolean) {}
    override fun beatAt(nanos: Long) = if (on) from + (nanos - at) / 1e9 * bpm / 60 else from
    override fun noteOn(midi: Int) {}
    override fun noteOff(midi: Int) {}
}

class SessionTest {
    private val sound = FakeSound()
    private var settings = Settings(speed = 100, countIn = true)
    private val ode = LESSONS.first { it.id == "ode1" }.score!!
    private fun session(mode: Mode, score: Score = ode, hand: Hand? = null, mic: Boolean = true) =
        Session(Plan("Teste", score, mode, Origin.Drill, hand), sound, { settings }, mic).also { it.start(); it.frame(sound.now) }
    private fun Session.run(seconds: Double, each: () -> Unit = {}) = repeat((seconds * 60).toInt()) { sound.now += 16_666_667; frame(sound.now); each() }

    @Test fun `espera, erra, acerta e termina`() {
        val s = session(Mode.WAIT)
        s.run(3.0); assertFalse(s.finished); assertEquals("Toque Mi com o dedo 3", s.say.title)
        s.press(62, sound.now, Source.MIC); assertEquals("Vá uma tecla para a direita", s.say.title); assertEquals("Ouvi: Ré", s.heard)
        for (n in ode.notes) { s.press(n.midi, sound.now, Source.MIC); s.run(0.4) }
        s.run(3.0); assertTrue(s.finished); assertEquals(14, s.practice.result().firstTry)
    }

    @Test fun `dicas somem conforme acerta e voltam ao errar`() {
        val s = session(Mode.WAIT, Score(line("C4 C4 C4 C4 C4 C4"), 120.0)); s.run(1.0)
        assertTrue(s.showsTarget())
        repeat(3) { s.press(60, sound.now, Source.TOUCH); s.run(0.6) }
        assertFalse(s.showsTarget())
        s.press(62, sound.now, Source.TOUCH); assertTrue(s.showsTarget())
    }

    @Test fun `seguir a musica nao trava no erro`() {
        settings = settings.copy(follow = true)
        val s = session(Mode.WAIT)
        repeat(ode.notes.size) { s.run(0.8); s.press(40, sound.now, Source.MIC) }
        s.run(4.0); assertTrue(s.finished); assertEquals(0, s.practice.result().hits)
    }

    @Test fun `no ritmo conta quatro e julga o momento da tecla`() {
        val s = session(Mode.RHYTHM)
        assertEquals(-4.0, s.beat); s.run(2.0); assertTrue(s.beat < 0)
        for (n in ode.notes) { while (s.beat < n.start + 0.3) s.run(0.02); s.press(n.midi, sound.now - 180_000_000, Source.MIC) } // microfone avisa 0,18 s depois
        s.run(4.0); assertTrue(s.finished)
        val r = s.practice.result(); assertEquals(15, r.hits); assertTrue(Math.abs(r.drift) < 0.05, "${r.drift}")
    }

    @Test fun `repete o trecho e acelera so quando acerta`() {
        settings = settings.copy(faster = true, speed = 60)
        val s = session(Mode.WAIT); s.changeLoop(0.0..4.0)
        repeat(2) { for (n in ode.notes.take(4)) { s.run(1.2); s.press(n.midi, sound.now, Source.USB) }; s.run(2.0) }
        assertEquals(2, s.loops); assertEquals(70, s.speed)
        s.run(1.0); s.press(30, sound.now, Source.USB)
        for (n in ode.notes.take(4)) { s.run(1.2); s.press(n.midi, sound.now, Source.USB) }
        s.run(2.0); assertEquals(3, s.loops); assertEquals(70, s.speed); assertFalse(s.finished)
        val r = session(Mode.RHYTHM); r.changeLoop(4.0..8.0); r.run(30.0); assertTrue(r.loops >= 2); assertTrue(r.beat in 4.0..8.1)
    }

    @Test fun `a outra mao so toca quando nao ha microfone`() {
        val two = SONGS[0].complete(null)
        session(Mode.RHYTHM, two, Hand.RIGHT, mic = false); assertEquals(setOf(Hand.LEFT), sound.played!!.hands)
        session(Mode.RHYTHM, two, Hand.RIGHT, mic = true); assertTrue(sound.played!!.notes.isEmpty())
    }

    @Test fun `pausa congela e a linha do tempo leva a outro ponto`() {
        val s = session(Mode.LISTEN); s.run(3.0); s.pause(); val b = s.beat; s.run(2.0); assertEquals(b, s.beat)
        s.resume(); s.goTo(8.0); s.run(0.1); assertTrue(s.beat in 8.0..8.4)
        s.run(20.0); assertTrue(s.finished)
    }

    /** Um pianista de verdade (gravado) toca a lição; o detector escuta e a prática avança sozinha. */
    private fun pianist(score: Score, noise: Float = 0.002f): Session {
        val dir = File("../core/src/test/resources/piano")
        fun tone(m: Int): FloatArray {
            val base = (24..96 step 3).minBy { Math.abs(it - m) }
            val b = File(dir, "${base}_v8.raw").readBytes(); val x = FloatArray(b.size / 2) { ((b[2 * it].toInt() and 255) or (b[2 * it + 1].toInt() shl 8)) / 32768f }
            val r = 2.0.pow((m - base) / 12.0); return FloatArray(((x.size - 2) / r).toInt()) { x[(it * r).toInt()] }
        }
        val s = session(Mode.WAIT, score)
        val d = Detector(); val rnd = java.util.Random(1)
        val voices = mutableListOf<Pair<FloatArray, IntArray>>()
        var wait = 60; var last = -1; var stuck = 0
        var frames = 0
        while (!s.finished && frames++ < 60 * 240) {
            sound.now += 20_000_000; s.frame(sound.now); d.expected = s.expected()
            if (s.practice.waiting && --wait <= 0) {
                if (s.practice.next == last) stuck++
                last = s.practice.next
                for (m in s.expected()) { voices.removeAll { it.second[1] == m }; voices += tone(m) to intArrayOf(0, m) }
                wait = 45
            }
            val block = FloatArray(441) { (rnd.nextGaussian() * noise).toFloat() }
            for ((x, p) in voices) for (i in 0 until 441) if (p[0] < x.size) block[i] += x[p[0]++] * 0.4f
            voices.removeAll { it.second[0] >= it.first.size }
            val before = s.practice.next
            d.process(block) { h -> if (h is Heard.Key) s.press(h.midi, sound.now, Source.MIC, h.db) }
            if (s.practice.next != before) wait = 8
        }
        println("pianista: ${s.practice.result().let { "${it.firstTry}/${it.total} de primeira" }}, repetiu $stuck, terminou=${s.finished}")
        return s
    }

    @Test fun `licoes tocadas de ponta a ponta pelo microfone`() {
        for (id in listOf("ode1", "acorde", "acordes2", "escalas")) {
            val s = pianist(LESSONS.first { it.id == id }.score!!)
            assertTrue(s.finished, id); assertTrue(s.practice.result().firstTry >= s.score.notes.size * 0.9, id)
        }
    }
}
