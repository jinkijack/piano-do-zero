package app.pianodozero

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pianodozero.audio.Decoder
import app.pianodozero.audio.Engine
import app.pianodozero.audio.Mic
import app.pianodozero.audio.Resampler
import app.pianodozero.audio.UsbPiano
import app.pianodozero.core.Heard
import app.pianodozero.core.LESSONS
import app.pianodozero.core.MidiException
import app.pianodozero.core.MidiFile
import app.pianodozero.core.Mode
import app.pianodozero.core.Result
import app.pianodozero.core.SONGS
import app.pianodozero.core.Score
import app.pianodozero.core.Transcriber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

enum class Tab(val label: String) { LESSONS("Lições"), SONGS("Músicas"), PROGRESS("Progresso"), SETTINGS("Ajustes") }

sealed interface Screen {
    data object Welcome : Screen
    data object PickLevel : Screen
    data object PickPiano : Screen
    data object MicIntro : Screen
    data object Usb : Screen
    data object SoundTest : Screen
    data class Home(val tab: Tab) : Screen
    data class Before(val lesson: String) : Screen
    data class Find(val lesson: String) : Screen
    data class Song(val id: String) : Screen
    data object Expedition : Screen
    data class Add(val slot: String?) : Screen
    data class Review(val score: Score, val title: String, val slot: String?) : Screen
    data class Play(val plan: Plan) : Screen
    data class Done(val plan: Plan, val result: Result) : Screen
    data object PracticeSettings : Screen
    data object Credits : Screen

    /** Telas de tocar ficam deitadas, para caber o piano inteiro. */
    val wide get() = this is Play || this is Find || this is SoundTest
}

/** Estado do app inteiro: onde a pessoa está, o som e o que ela está ouvindo. */
class AppState(private val context: Context, val store: Store, val engine: Engine, val mic: Mic, val usb: UsbPiano) {
    val stack = mutableStateListOf<Screen>(if (store.settings.ready) Screen.Home(Tab.LESSONS) else Screen.Welcome)
    val screen get() = stack.last()

    /** Quem recebe as teclas agora: a prática, o teste de som ou a busca de teclas. */
    var listener: ((midi: Int, down: Boolean, nanos: Long, source: Source, level: Double?) -> Unit)? = null
    var onNoise: (() -> Unit)? = null

    /** Prática aberta: continua de onde parou ao voltar dos ajustes. */
    var live: Session? = null

    var micWorks by mutableStateOf(false)
        private set
    var reading by mutableFloatStateOf(-1f)
        private set
    var importError by mutableStateOf<String?>(null)
    private var job: Job? = null

    init {
        engine.volume = store.settings.volume / 100f
        mic.detector.sensitivity = store.settings.sensitivity / 100f
        mic.onHeard = { h, at ->
            when (h) {
                is Heard.Key -> { micWorks = true; listener?.invoke(h.midi, true, at, Source.MIC, h.db); listener?.invoke(h.midi, false, at, Source.MIC, null) }
                is Heard.Noise -> heardNoise()
            }
        }
        usb.onKey = { m, down, velocity, at -> listener?.invoke(m, down, at, Source.USB, 40 * Math.log10(velocity / 127.0 + 0.001)) }
    }

    // Um ruído solto é normal; vários seguidos merecem aviso.
    private var noises = 0
    private var lastNoise = 0L
    private fun heardNoise() {
        val now = System.nanoTime()
        noises = if (now - lastNoise < 2_500_000_000L) noises + 1 else 1
        lastNoise = now
        if (noises >= 3) { noises = 0; onNoise?.invoke() }
    }

    fun go(s: Screen) { stack += s }
    fun swap(s: Screen) { stack[stack.size - 1] = s }
    fun back() { if (stack.size > 1) stack.removeAt(stack.size - 1) }
    fun home(tab: Tab) { stack.clear(); stack += Screen.Home(tab) }

    /** Se o app deve escutar pelo microfone. */
    val usesMic get() = store.settings.instrument != Instrument.USB || usb.name == null
    fun listen(on: Boolean): Boolean {
        if (!on || !usesMic) { mic.stop(); micWorks = false; return false }
        micWorks = mic.start()
        return micWorks
    }

    fun touch(midi: Int) {
        mic.detector.mute(Mic.RATE * 3 / 4) // o som sai do próprio celular
        engine.noteOn(midi)
        listener?.invoke(midi, true, System.nanoTime(), Source.TOUCH, null)
    }
    fun lift(midi: Int) { engine.noteOff(midi); listener?.invoke(midi, false, System.nanoTime(), Source.TOUCH, null) }

    fun title(id: String) = SONGS.firstOrNull { it.id == id }?.title ?: store.mine.firstOrNull { it.id == id }?.title ?: ""

    fun openLesson(id: String) {
        if (LESSONS.none { it.id == id }) go(Screen.Song(id)) else go(Screen.Before(id))
    }

    fun planLesson(id: String, mode: Mode): Plan {
        val l = LESSONS.first { it.id == id }
        return Plan(l.title, l.score!!, mode, Origin.OfLesson(id), view = if (l.reading) View.SCORE else null, nameless = l.nameless)
    }

    /** Guarda o que foi praticado e mostra o resultado. */
    fun finish(session: Session) {
        live = null
        val r = session.practice.result()
        store.addTime(session.seconds)
        if (session.plan.mode == Mode.LISTEN) { back(); return }
        store.addConfusions(r.confusions)
        val percent = Math.round(r.accuracy * 100).toInt()
        when (val o = session.plan.origin) {
            is Origin.OfLesson -> if (percent >= 70) store.lessonDone(o.id)
            is Origin.OfSong -> {
                store.songPlayed("${o.id}/${if (o.complete) "completa" else "simples"}", percent)
                if (percent >= 70) store.lessonDone(o.id)
            }
            Origin.Drill -> if (percent >= 80) store.clearConfusions()
        }
        swap(Screen.Done(session.plan, r))
    }

    fun leave(session: Session) { live = null; store.addTime(session.seconds); back() }

    // Importação

    private fun nameOf(uri: Uri): String {
        val name = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: Exception) { Log.w("Piano", "Sem nome de arquivo", e); null }
        return (name ?: "Minha música").substringBeforeLast('.').replace('_', ' ').take(60)
    }

    fun importMidi(scope: CoroutineScope, uri: Uri, slot: String?) {
        importError = null
        scope.launch {
            try {
                val score = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readNBytesCompat(5_000_000) } ?: throw IOException("vazio")
                    MidiFile.read(bytes)
                }
                go(Screen.Review(score, slot ?: nameOf(uri), slot))
            } catch (e: MidiException) {
                importError = e.message
            } catch (e: Exception) {
                Log.w("Piano", "MIDI não abriu", e)
                importError = "Não consegui abrir este arquivo. Escolha outro."
            }
        }
    }

    fun importAudio(scope: CoroutineScope, uri: Uri, slot: String?) {
        importError = null
        reading = 0f
        job = scope.launch {
            try {
                val score = withContext(Dispatchers.Default) {
                    val t = Transcriber(Mic.RATE)
                    var resampler: Resampler? = null
                    val fd = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: throw IOException("vazio")
                    fd.use {
                        Decoder.stream(it) { rate, pcm, count, done ->
                            val r = resampler ?: Resampler(rate, Mic.RATE).also { n -> resampler = n }
                            val x = r.run(pcm, count)
                            t.feed(x, r.count)
                            reading = done
                            isActive
                        }
                    }
                    if (isActive) t.finish() else null
                }
                if (!isActive) return@launch
                if (score == null) importError = "Não achei notas de piano nesta gravação."
                else go(Screen.Review(score, slot ?: nameOf(uri), slot))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Piano", "Gravação não abriu", e)
                importError = "Não consegui abrir esta gravação. Tente MP3, WAV ou FLAC."
            } finally {
                reading = -1f
            }
        }
    }

    fun cancelReading() { job?.cancel(); reading = -1f }
}

private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val b = ByteArray(16384)
    while (true) {
        val n = read(b)
        if (n < 0) return out.toByteArray()
        out.write(b, 0, n)
        if (out.size() > max) throw IOException("Arquivo grande demais")
    }
}
