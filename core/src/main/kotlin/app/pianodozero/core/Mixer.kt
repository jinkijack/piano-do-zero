package app.pianodozero.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** Uma gravação de piano: [pcm] mono, na taxa [rate], da nota [midi]. */
class Sample(val midi: Int, val rate: Int, val pcm: FloatArray)

/**
 * Mistura as notas e é o relógio da música: cada nota começa na amostra exata.
 * Só a thread de áudio chama [render]; os comandos chegam pela fila.
 */
class Mixer(private val rate: Int) {
    private class Voice(val key: Int, val s: Sample, val step: Double, val gain: Float) {
        var pos = 0.0
        var level = 1f
        var left = Long.MAX_VALUE
        var fading = false
    }

    @Volatile var samples: List<Sample> = emptyList()
    @Volatile var volume = 0.8f
    private val commands = java.util.concurrent.ConcurrentLinkedQueue<() -> Unit>()
    private val voices = ArrayList<Voice>()
    private val clickWave = FloatArray(rate / 40) { i -> // acima da faixa que o app escuta
        (sin(2 * PI * 6200 * i / rate) * exp(-i * 160.0 / rate)).toFloat()
    }
    private var clickPos = -1
    private var clickGain = 0f

    // Transporte
    private var notes: List<Note> = emptyList()
    private var nextNote = 0
    private var running = false
    private var beatsPerFrame = 0.0
    private var clicks = false
    private var beatsPerBar = 4.0
    private var pickup = 0.0
    private var nextClick = 0L
    private var playNotes = true

    /** Batida no fim do último bloco renderizado. */
    @Volatile var beat = 0.0
        private set
    /** Batidas por quadro no último bloco; zero quando parado. */
    @Volatile var speed = 0.0
        private set
    /** Total de quadros já produzidos. */
    @Volatile var frames = 0L
        private set

    /** Último ponto em que a música mudou de lugar ou de velocidade. */
    class Epoch(val frame: Long, val beat: Double, val perFrame: Double)
    @Volatile private var epoch = Epoch(0, 0.0, 0.0)

    /** Em que batida a música está quando o quadro [frame] sai do alto-falante. */
    fun beatAt(frame: Double): Double {
        val e = epoch
        return if (frame <= e.frame) e.beat else e.beat + (frame - e.frame) * e.perFrame
    }
    private fun mark() { epoch = Epoch(frames, beat, if (running) beatsPerFrame else 0.0) }

    fun noteOn(midi: Int, gain: Float = 0.9f) { commands += { start(midi, gain, Long.MAX_VALUE, 1000 + midi) } }
    fun noteOff(midi: Int) { commands += { voices.forEach { if (it.key == 1000 + midi) it.fading = true } } }

    /** Começa em [from] batidas (negativo = contagem). [audible] = o app toca as notas. */
    fun play(score: Score, bpm: Double, from: Double, audible: Boolean, clicks: Boolean) {
        commands += {
            silence()
            notes = score.notes
            playNotes = audible
            this.clicks = clicks
            beatsPerBar = score.beatsPerBar
            pickup = score.pickup
            beatsPerFrame = bpm / 60 / rate
            place(from)
            running = true
            mark()
        }
    }
    fun setBpm(bpm: Double) { commands += { beatsPerFrame = bpm / 60 / rate; mark() } }
    fun setClicks(on: Boolean) { commands += { clicks = on } }
    fun pause() { commands += { running = false; silence(); mark() } }
    fun resume() { commands += { running = true; mark() } }
    fun seek(to: Double) { commands += { silence(); place(to); mark() } }

    private fun place(to: Double) {
        beat = to
        nextNote = notes.indexOfFirst { it.start >= to - 1e-6 }.let { if (it < 0) notes.size else it }
        nextClick = Math.ceil((to - pickup) - 1e-6).toLong()
    }

    private fun silence() { voices.forEach { it.fading = true } }

    private fun start(midi: Int, gain: Float, frames: Long, key: Int) {
        val s = samples.minByOrNull { abs(it.midi - midi) } ?: return
        voices.forEach { if (it.key == key) it.fading = true }
        if (voices.size > 40) voices.removeAt(0)
        voices += Voice(key, s, 2.0.pow((midi - s.midi) / 12.0) * s.rate / rate, gain).also { it.left = frames }
    }

    fun render(out: FloatArray, frames: Int = out.size) {
        while (true) (commands.poll() ?: break)()
        java.util.Arrays.fill(out, 0, frames, 0f)
        var done = 0
        while (done < frames) {
            var chunk = frames - done
            if (running) {
                // Corta o bloco exatamente onde a próxima nota ou batida começa.
                val upcoming = notes.getOrNull(nextNote)?.start
                val click = nextClick + pickup
                val event = minOf(upcoming ?: Double.MAX_VALUE, click)
                val wait = Math.ceil((event - beat) / beatsPerFrame - 1e-6)
                if (wait <= 0) {
                    if (upcoming != null && upcoming <= click) {
                        val n = notes[nextNote++]
                        if (playNotes) start(n.midi, 0.85f, (n.length / beatsPerFrame * 0.97).toLong(), n.midi)
                    } else {
                        val inBar = Math.floorMod(nextClick, Math.max(1, Math.round(beatsPerBar)))
                        if (clicks || click < -1e-6) { clickPos = 0; clickGain = if (inBar == 0L) 0.5f else 0.28f }
                        nextClick++
                    }
                    continue
                }
                if (wait < chunk) chunk = wait.toInt()
            }
            mix(out, done, chunk)
            if (running) beat += beatsPerFrame * chunk
            done += chunk
            this.frames += chunk
        }
        speed = if (running) beatsPerFrame else 0.0
    }

    private fun mix(out: FloatArray, at: Int, count: Int) {
        val fade = exp(-1.0 / (0.07 * rate)).toFloat()
        val it = voices.iterator()
        while (it.hasNext()) {
            val v = it.next()
            val pcm = v.s.pcm
            var over = false
            for (i in 0 until count) {
                val p = v.pos.toInt()
                if (p + 1 >= pcm.size || v.level < 1e-3f) { over = true; break }
                if (--v.left <= 0) v.fading = true
                if (v.fading) v.level *= fade
                val f = (v.pos - p).toFloat()
                out[at + i] += (pcm[p] * (1 - f) + pcm[p + 1] * f) * v.level * v.gain * volume
                v.pos += v.step
            }
            if (over) it.remove()
        }
        if (clickPos >= 0) for (i in 0 until count) {
            if (clickPos >= clickWave.size) { clickPos = -1; break }
            out[at + i] += clickWave[clickPos++] * clickGain
        }
        for (i in at until at + count) { val x = out[i]; out[i] = if (abs(x) < 0.7f) x else Math.copySign(1f - 0.3f * exp(-(abs(x) - 0.7f) / 0.3f), x) }
    }
}
