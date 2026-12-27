package app.pianodozero.core

import java.io.File
import kotlin.math.abs
import kotlin.test.*

class RulesTest {
    private val ode = LESSONS.first { it.id == "ode1" }.score!!
    private fun hands(s: Score) = s.notes.groupBy { it.hand }.mapValues { it.value.size }

    @Test fun `nomes e direcoes`() {
        assertEquals("Lá♯", noteName(70)); assertEquals("Si♭", noteName(70, flats = true)); assertEquals("B♭", noteName(70, Naming.C_D_E, true))
        assertEquals("Vá uma tecla para a direita" to "Você tocou Ré. O Mi é a próxima branca à direita.", directionHint(62, 64))
        assertTrue(directionHint(48, 60).first.contains("à direita"))
    }

    @Test fun `modo espera segue quem toca`() {
        val p = Practice(ode, Mode.WAIT); val c = Coach(p, Naming.DO_RE_MI)
        repeat(200) { p.tick(0.05) }
        assertEquals(0.0, p.beat); assertTrue(p.waiting)
        assertEquals("Toque Mi com o dedo 3", c.prompt(false, 60).title)
        val w = p.press(62) as PressResult.Wrong
        assertEquals("Vá uma tecla para a direita", c.wrong(w).title)
        val h = p.press(64) as PressResult.Hit
        assertFalse(h.firstTry); assertEquals("A próxima é a mesma tecla.", c.right(h).detail)
        for (n in p.notes.drop(1)) { p.tick(0.1); assertIs<PressResult.Hit>(p.press(n.midi)) }
        repeat(500) { p.tick(0.05) }
        assertTrue(p.done)
        val r = p.result()
        assertEquals(15, r.total); assertEquals(14, r.firstTry)
        assertEquals("Ré no lugar de Mi, 1 vez", Coach.report(r, Mode.WAIT, Naming.DO_RE_MI)[0].first)
    }

    @Test fun `acorde incompleto diz o que falta`() {
        val p = Practice(Score(line("C4+E4+G4/4=1,3,5"), 80.0), Mode.WAIT); val c = Coach(p, Naming.DO_RE_MI)
        assertEquals("Toque Dó, Mi e Sol juntos", c.prompt(false, 60).title)
        p.press(60); val h = p.press(67) as PressResult.Hit
        assertEquals("Falta o Mi", c.right(h).title); assertEquals("Toque os três juntos: dedos 1, 3 e 5.", c.right(h).detail)
        assertEquals(PressResult.Ignored, p.press(60))
        assertEquals("Isso, Dó, Mi e Sol", c.right(p.press(64) as PressResult.Hit).title)
    }

    @Test fun `modo ritmo marca perdidas e adiantadas`() {
        val p = Practice(ode, Mode.RHYTHM)
        p.moveTo(0.1); assertIs<PressResult.Hit>(p.press(64))
        p.moveTo(2.0); assertEquals(NoteState.MISSED, p.states[1])
        assertTrue(p.press(65, at = 1.8) is PressResult.Hit)
        p.moveTo(99.0); assertTrue(p.done); assertEquals(2, p.result().hits); assertNotNull(p.result().hardSpot)
    }

    @Test fun `ouvir anda sozinho e da para voltar`() {
        val p = Practice(ode, Mode.LISTEN); p.moveTo(5.5); assertEquals(6, p.next); p.seek(2.0); assertEquals(2, p.next)
        p.moveTo(100.0); assertTrue(p.done)
    }

    @Test fun `midi vai e volta`() {
        val s = MidiFile.read(MidiFile.write(SONGS[0].complete(null)))
        assertEquals(hands(SONGS[0].complete(null)), hands(s)); assertEquals(100.0, s.bpm, 0.1)
        for (bad in listOf(ByteArray(0), ByteArray(40) { 7 }, MidiFile.write(ode).copyOf(60))) assertFailsWith<MidiException> { MidiFile.read(bad) }
    }

    @Test fun `todas as licoes tem compassos e dedos coerentes`() {
        assertEquals(LESSONS.size, LESSONS.map { it.id }.toSet().size)
        for (l in LESSONS) {
            assertTrue((l.score == null) != l.steps.isEmpty(), l.id)
            val s = l.score ?: continue
            assertEquals(0.0, s.length % s.beatsPerBar, 1e-6, "${l.id} tem ${s.length} batidas")
            s.notes.forEach { assertTrue(it.finger in 1..5, "${l.id} $it") }
            // Num mesmo momento, um dedo não toca duas teclas.
            s.notes.groupBy { it.start to it.hand }.values.forEach { g -> assertEquals(g.size, g.map { it.finger }.toSet().size, l.id) }
        }
    }

    @Test fun `todas as musicas nas duas versoes`() {
        val dir = File("../app/src/main/assets/songs")
        for (song in SONGS) {
            val midi = song.file?.let { File(dir, "$it.mid").readBytes() }
            val a = song.simplified(midi); val b = song.complete(midi)
            println("%-14s simples %4d notas %5.0f bat %s | completa %5d notas %5.0f bat %s bemol=%s".format(song.id, a.notes.size, a.length, hands(a), b.notes.size, b.length, hands(b), b.flats))
            assertTrue(a.notes.size < b.notes.size || a.length < b.length, song.id)
            assertTrue(b.notes.all { it.midi in LOWEST..HIGHEST && it.length > 0 && it.start >= 0 })
            for (s in listOf(a, b)) assertTrue(s.notes.groupBy { it.hand }.values.all { h -> h.count { it.finger == null } < h.size / 20 + 1 }, song.id)
            // As duas mãos terminam juntas (as escritas à mão).
            if (song.file == null && b.hands.size == 2) assertEquals(b.notes.filter { it.hand == Hand.LEFT }.maxOf { it.end }, b.notes.filter { it.hand == Hand.RIGHT }.maxOf { it.end }, 1.01, song.id)
        }
    }

    @Test fun `dedos automaticos fazem a escala`() {
        val s = withFingers(Score(line("C4 D4 E4 F4 G4 A4 B4 C5"), 60.0))
        println("escala: ${s.notes.map { it.finger }}")
        assertEquals(listOf(1, 2, 3, 1, 2, 3, 4, 5), s.notes.map { it.finger })
        assertEquals(listOf(1, 3, 5), withFingers(Score(line("C4+E4+G4"), 60.0)).notes.map { it.finger })
        assertEquals(listOf(5, 3, 1), withFingers(Score(line("C3+E3+G3", Hand.LEFT), 60.0)).notes.map { it.finger })
    }

    @Test fun `mixer comeca cada nota na amostra certa`() {
        val m = Mixer(48000); m.volume = 1f
        m.samples = listOf(Sample(60, 48000, FloatArray(48000) { 0.5f }))
        m.play(Score(listOf(Note(60, 1.0, 0.5), Note(60, 2.0, 0.5)), 120.0), 120.0, 0.0, audible = true, clicks = false)
        val out = FloatArray(48000); val block = FloatArray(333)
        for (i in 0 until 144) { m.render(block); block.copyInto(out, i * 333) }
        assertEquals(24000, out.indexOfFirst { it > 0.1f }, "primeira nota")
        assertTrue(abs(m.beat - 144 * 333 / 24000.0) < 1e-6)
        m.seek(1.0); m.pause(); m.render(block); assertEquals(1.0, m.beat); assertEquals(0.0, m.speed)
        assertEquals(1.0, m.beatAt(1e9)); m.setBpm(60.0); m.resume(); m.render(block)
        assertEquals(1.0 + 100 / 48000.0, m.beatAt(m.frames - 333 + 100.0), 1e-9)
    }

    @Test fun `som e regua andam juntos na musica toda`() {
        val s = SONGS[0].complete(null); val m = Mixer(44100)
        m.play(s, 137.0, 0.0, true, true)
        val b = FloatArray(512); var frames = 0L
        while (m.beat < s.length) { m.render(b); frames += 512 }
        assertEquals(frames / 44100.0 * 137 / 60, m.beat, 1e-4)
    }
}
