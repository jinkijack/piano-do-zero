package app.pianodozero

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pianodozero.audio.Sound
import app.pianodozero.core.Coach
import app.pianodozero.core.Hand
import app.pianodozero.core.Mode
import app.pianodozero.core.NoteState
import app.pianodozero.core.Practice
import app.pianodozero.core.PressResult
import app.pianodozero.core.Say
import app.pianodozero.core.Score
import app.pianodozero.core.Tone
import app.pianodozero.core.noteName
import kotlin.math.roundToInt

enum class Source { MIC, USB, TOUCH }

/** De onde a música veio, para salvar o progresso e voltar ao lugar certo. */
sealed interface Origin {
    data class OfLesson(val id: String) : Origin
    data class OfSong(val id: String, val complete: Boolean) : Origin
    data object Drill : Origin
}

/** O que tocar e como. [full] tem as duas mãos; [hand] escolhe só uma. */
data class Plan(
    val title: String,
    val full: Score,
    val mode: Mode,
    val origin: Origin,
    val hand: Hand? = null,
    val view: View? = null,
    val nameless: Boolean = false,
)

/** Uma prática em andamento: junta relógio, regras, frases e o que acende na tela. */
class Session(val plan: Plan, private val sound: Sound, private val settings: () -> Settings, var micOn: Boolean) {
    val score = plan.full.only(plan.hand)
    val practice = Practice(score, plan.mode)
    private val naming get() = settings().naming
    private val coach = Coach(practice, naming, plan.nameless)

    var beat by mutableDoubleStateOf(practice.beat)
        private set
    /** Muda quando notas ou teclas mudam de estado. */
    var version by mutableIntStateOf(0)
        private set
    var say by mutableStateOf(Say("", ""))
        private set
    var heard by mutableStateOf("")
        private set
    var speed by mutableIntStateOf(if (plan.mode == Mode.LISTEN) maxOf(settings().speed, 60) else settings().speed)
        private set
    var paused by mutableStateOf(false)
        private set
    var finished by mutableStateOf(false)
        private set
    /** Trecho repetido, em batidas. */
    var loop by mutableStateOf<ClosedFloatingPointRange<Double>?>(null)
        private set
    var loops by mutableIntStateOf(0)
        private set
    private var loopErrors = 0

    /** Teclas que acabaram de ser tocadas: certa ou errada, até quando. */
    class Flash(val right: Boolean, val until: Long)
    val flashes = HashMap<Int, Flash>()
    private val held = HashSet<Int>()

    private var last = 0L
    private var sayUntil = 0L
    private var waitingSince = 0L
    private var waitingFor = -1
    private var errorsHere = 0
    private var played = 0.0
    /** Quantas vezes seguidas cada tecla saiu certa sem ajuda. */
    private val known = HashMap<Int, Int>()

    val bpm get() = score.bpm * speed / 100
    val duration get() = score.length / score.bpm * 60
    val seconds get() = played.roundToInt()

    fun start(from: Double = 0.0) {
        val clock = plan.mode != Mode.WAIT
        if (clock) {
            val count = if (plan.mode == Mode.RHYTHM && settings().countIn) maxOf(score.beatsPerBar, 3.0) else 1.0
            sound.play(music(), bpm, from - count, audible = true, clicks = clicks())
            beat = from - count
        }
        practice.seek(if (clock) from else from - 1)
        speak()
    }

    private fun clicks() = plan.mode == Mode.RHYTHM && settings().metronome

    /** O que o app toca: tudo ao ouvir; a outra mão quando não há microfone para confundir. */
    private fun music(): Score = when {
        plan.mode == Mode.LISTEN -> score
        plan.hand != null && !micOn -> plan.full.only(Hand.entries.first { it != plan.hand })
        else -> score.copy(emptyList())
    }

    fun frame(now: Long) {
        val dt = if (last == 0L) 0.0 else ((now - last) / 1e9).coerceIn(0.0, 0.1)
        last = now
        if (paused || finished) return
        played += dt
        val before = practice.version
        if (plan.mode == Mode.WAIT) {
            practice.tick(dt * bpm / 60)
            beat = practice.beat
        } else {
            val b = sound.beatAt(now - settings().offset * 1_000_000L)
            beat = b
            if (b >= 0) practice.moveTo(b)
        }
        if (practice.version != before) version++
        if (flashes.values.removeAll { it.until < now }) version++
        repeatLoop()
        if (practice.done && loop == null) { finished = true; sound.pause(); return }
        if (practice.next != waitingFor) { waitingFor = practice.next; waitingSince = now; errorsHere = 0 }
        if (sayUntil in 1..now) { sayUntil = 0; speak() }
    }

    private fun repeatLoop() {
        val l = loop ?: return
        val resolved = practice.next >= practice.notes.size || practice.notes[practice.next].start >= l.endInclusive - 1e-6
        val end = if (plan.mode == Mode.WAIT) resolved && beat >= minOf(l.endInclusive, score.length) - 1e-6 || practice.done else beat >= l.endInclusive
        if (!end) return
        val missed = loopErrors + practice.notes.indices.count { practice.notes[it].start in l.start..(l.endInclusive - 1e-6) && practice.states[it] == NoteState.MISSED }
        if (settings().faster && missed == 0 && plan.mode != Mode.LISTEN) changeSpeed(speed + 5)
        loopErrors = 0
        loops++
        goTo(l.start)
    }

    fun press(midi: Int, nanos: Long, source: Source, level: Double? = null) {
        if (paused || finished) return
        held += midi
        version++
        val at = if (plan.mode == Mode.RHYTHM) sound.beatAt(nanos - settings().offset * 1_000_000L) else beat
        val chord = practice.chord()
        when (val r = practice.press(midi, at, level)) {
            is PressResult.Hit -> {
                flashes[midi] = Flash(true, last + 450_000_000)
                known.merge(midi, 1, Int::plus)
                tell(coach.right(r), 1_100)
                val soFar = chord.filter { practice.states[it] == NoteState.HIT }.map { noteName(practice.notes[it].midi, naming, score.flats) }
                heard = "Ouvi: " + if (chord.size > 1) app.pianodozero.core.joinNames(soFar) else name(midi) + timing(r.offset)
            }
            is PressResult.Wrong -> {
                flashes[midi] = Flash(false, last + 900_000_000)
                known[practice.notes[r.target].midi] = 0
                errorsHere++
                loopErrors++
                heard = "Ouvi: ${name(midi)}"
                tell(coach.wrong(r), 3_500)
                if (settings().follow) practice.skip()
            }
            PressResult.Ignored -> if (source == Source.MIC) heard = "Ouvi: ${name(midi)}"
        }
        version++
    }

    fun release(midi: Int) { if (held.remove(midi)) version++ }

    fun noise() {
        if (paused || finished || plan.mode == Mode.LISTEN) return
        heard = "Som misturado"
        tell(Coach.NOISE, 3_000)
    }

    private fun name(midi: Int) = noteName(midi, naming, score.flats)
    private fun timing(offset: Double) = if (plan.mode != Mode.RHYTHM) "" else if (offset < -0.16) ", cedo" else if (offset > 0.16) ", tarde" else ", na hora"

    private fun tell(s: Say, millis: Long) { say = s; sayUntil = if (s.tone == Tone.ASK) 0 else maxOf(1, last + millis * 1_000_000) }
    private fun speak() { say = coach.prompt((plan.view ?: settings().view) == View.SCORE, speed) }

    /** Notas pedidas agora; para o microfone saber o que conferir. */
    fun expected(): Set<Int> = when (plan.mode) {
        Mode.LISTEN -> emptySet()
        Mode.WAIT -> practice.current().mapTo(HashSet()) { practice.notes[it].midi }
        Mode.RHYTHM -> practice.notes.indices.asSequence().drop(practice.next).takeWhile { practice.notes[it].start < beat + 0.5 }
            .filter { practice.states[it] == NoteState.PENDING }.mapTo(HashSet()) { practice.notes[it].midi }
    }

    /** Se a tecla pedida deve ficar acesa, conforme o ajuste de dicas. */
    fun showsTarget(): Boolean {
        if (plan.mode != Mode.WAIT) return true
        val stuck = errorsHere > 0 || last - waitingSince > 5_000_000_000L
        return when (settings().hints) {
            Hints.ALWAYS -> true
            Hints.ON_ERROR -> stuck
            Hints.FADE -> stuck || practice.current().any { (known[practice.notes[it].midi] ?: 0) < 3 }
        }
    }

    /** Teclas acesas agora, pela mão que as toca. */
    fun lit(): Map<Int, Hand> {
        if (plan.mode == Mode.WAIT) return if (showsTarget()) practice.current().associate { practice.notes[it].midi to practice.notes[it].hand } else emptyMap()
        return practice.notes.filter { beat >= it.start - 0.02 && beat < it.end - 0.06 }.associate { it.midi to it.hand }
    }

    fun pause() { if (paused || finished) return; paused = true; sound.pause() }
    fun resume() { if (!paused) return; paused = false; last = 0; if (plan.mode != Mode.WAIT) sound.resume() }

    fun goTo(to: Double) {
        val t = to.coerceIn(0.0, maxOf(0.0, score.length - 0.5))
        practice.seek(if (plan.mode == Mode.WAIT) t - 0.5 else t)
        if (plan.mode != Mode.WAIT) sound.seek(t)
        beat = t
        flashes.clear()
        errorsHere = 0
        version++
        sayUntil = 0
        speak()
    }

    fun restart() { paused = false; finished = false; last = 0; loopErrors = 0; flashes.clear(); start(loop?.start ?: 0.0) }

    fun changeSpeed(percent: Int) {
        speed = percent.coerceIn(25, 150)
        if (plan.mode != Mode.WAIT) sound.setBpm(bpm)
        if (sayUntil == 0L) speak()
    }

    fun changeLoop(range: ClosedFloatingPointRange<Double>?) {
        loop = range
        loopErrors = 0
        if (range != null && beat !in range) goTo(range.start)
    }

    fun refresh() { sound.setClicks(clicks()); speak(); version++ }
}
