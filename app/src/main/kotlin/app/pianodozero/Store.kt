package app.pianodozero

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pianodozero.core.Confusion
import app.pianodozero.core.LESSONS
import app.pianodozero.core.Level
import app.pianodozero.core.MidiFile
import app.pianodozero.core.Naming
import app.pianodozero.core.PIECE_LESSONS
import app.pianodozero.core.SONGS
import app.pianodozero.core.Score
import app.pianodozero.core.simplify
import app.pianodozero.core.withFingers
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.UUID

enum class Instrument(val label: String) { ACOUSTIC("Piano acústico"), SPEAKER("Teclado com alto-falante"), USB("Teclado com cabo USB") }
enum class View(val label: String) { STEPS("Passo a passo"), CASCADE("Cascata"), SCORE("Partitura") }
enum class Hints(val label: String) { FADE("Diminui conforme eu acerto"), ALWAYS("Sempre"), ON_ERROR("Só quando eu errar") }

data class Settings(
    val ready: Boolean = false,
    val level: Level = Level.BEGINNER,
    val instrument: Instrument = Instrument.ACOUSTIC,
    val naming: Naming = Naming.DO_RE_MI,
    val view: View = View.STEPS,
    val hints: Hints = Hints.FADE,
    /** Ao errar, a música segue em vez de esperar. */
    val follow: Boolean = false,
    val speed: Int = 60,
    val ahead: Int = 5,
    /** Atraso do som em relação à imagem, em milissegundos. */
    val offset: Int = 0,
    val volume: Int = 70,
    val metronome: Boolean = true,
    val countIn: Boolean = true,
    val faster: Boolean = false,
    val sensitivity: Int = 50,
    val reminder: Int? = null,
)

/** Uma música colocada pela pessoa. [slot] é o nome da faixa de Expedition 33 que ela preenche. */
data class UserSong(val id: String, val title: String, val file: String, val cover: String, val slot: String? = null)

data class Progress(
    val lessons: Set<String> = emptySet(),
    /** Chave "id/simples" ou "id/completa" → melhor aproveitamento, em %. */
    val songs: Map<String, Int> = emptyMap(),
    /** Dia (epoch) → segundos praticados. */
    val days: Map<Long, Int> = emptyMap(),
    val confusions: Map<Confusion, Int> = emptyMap(),
)

/** Tudo o que fica guardado no celular. */
class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("piano", Context.MODE_PRIVATE)

    var settings by mutableStateOf(readSettings())
        private set
    var progress by mutableStateOf(readProgress())
        private set
    var mine by mutableStateOf(readSongs())
        private set
    private var scores = HashMap<String, Score>()

    fun update(change: Settings.() -> Settings) {
        settings = settings.change()
        val s = settings
        prefs.edit().putString("settings", JSONObject().apply {
            put("ready", s.ready); put("level", s.level.name); put("instrument", s.instrument.name); put("naming", s.naming.name)
            put("view", s.view.name); put("hints", s.hints.name); put("follow", s.follow); put("speed", s.speed); put("ahead", s.ahead)
            put("offset", s.offset); put("volume", s.volume); put("metronome", s.metronome); put("countIn", s.countIn)
            put("faster", s.faster); put("sensitivity", s.sensitivity); s.reminder?.let { put("reminder", it) }
        }.toString()).apply()
    }

    private fun json(key: String): JSONObject = try {
        JSONObject(prefs.getString(key, null) ?: "{}")
    } catch (e: JSONException) {
        Log.w("Piano", "Dados de $key ilegíveis; começando de novo", e)
        JSONObject()
    }

    private inline fun <reified T : Enum<T>> JSONObject.enum(key: String, or: T): T = enumValues<T>().firstOrNull { it.name == optString(key) } ?: or

    private fun readSettings(): Settings {
        val j = json("settings")
        val d = Settings()
        return Settings(
            j.optBoolean("ready"), j.enum("level", d.level), j.enum("instrument", d.instrument), j.enum("naming", d.naming),
            j.enum("view", d.view), j.enum("hints", d.hints), j.optBoolean("follow"), j.optInt("speed", d.speed).coerceIn(25, 150),
            j.optInt("ahead", d.ahead).coerceIn(2, 8), j.optInt("offset").coerceIn(-300, 300), j.optInt("volume", d.volume).coerceIn(0, 100),
            j.optBoolean("metronome", true), j.optBoolean("countIn", true), j.optBoolean("faster"), j.optInt("sensitivity", 50).coerceIn(0, 100),
            if (j.has("reminder")) j.optInt("reminder") else null,
        )
    }

    private fun readProgress(): Progress {
        val j = json("progress")
        fun <T> map(key: String, make: (String) -> T): Map<T, Int> = j.optJSONObject(key)?.let { o -> o.keys().asSequence().associate { make(it) to o.optInt(it) } } ?: emptyMap()
        return Progress(
            j.optJSONArray("lessons")?.let { a -> (0 until a.length()).map(a::getString).toSet() } ?: emptySet(),
            map("songs") { it }, map("days") { it.toLongOrNull() ?: 0L },
            map("confusions") { k -> k.split(">").let { Confusion(it[0].toIntOrNull() ?: 60, it.getOrNull(1)?.toIntOrNull() ?: 60) } },
        )
    }

    private fun save(p: Progress) {
        progress = p
        prefs.edit().putString("progress", JSONObject().apply {
            put("lessons", JSONArray(p.lessons.toList()))
            put("songs", JSONObject(p.songs as Map<*, *>))
            put("days", JSONObject(p.days.mapKeys { it.key.toString() } as Map<*, *>))
            put("confusions", JSONObject(p.confusions.mapKeys { "${it.key.expected}>${it.key.played}" } as Map<*, *>))
        }.toString()).apply()
    }

    fun lessonDone(id: String) = save(progress.copy(lessons = progress.lessons + id))
    fun songPlayed(key: String, percent: Int) = save(progress.copy(songs = progress.songs + (key to maxOf(percent, progress.songs[key] ?: 0))))
    fun addTime(seconds: Int) {
        if (seconds <= 0) return
        val day = LocalDate.now().toEpochDay()
        save(progress.copy(days = progress.days.filterKeys { it > day - 400 } + (day to (progress.days[day] ?: 0) + seconds)))
    }
    fun addConfusions(new: Map<Confusion, Int>) {
        if (new.isEmpty()) return
        val all = progress.confusions.toMutableMap()
        // Só importa a nota, não a região do piano.
        new.forEach { (c, n) -> all.merge(Confusion(c.expected % 12, c.played % 12), n, Int::plus) }
        save(progress.copy(confusions = all.filterKeys { it.expected != it.played }))
    }
    fun clearConfusions() = save(progress.copy(confusions = emptyMap()))

    /** Minutos de segunda a domingo desta semana. */
    fun week(): List<Int> {
        val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay()
        return (0..6).map { ((progress.days[monday + it] ?: 0) + 30) / 60 }
    }

    /** Próxima lição ainda não feita do nível. */
    fun nextLesson(level: Level): String? = lessonIds(level).firstOrNull { it !in progress.lessons }

    fun score(id: String, complete: Boolean): Score = scores.getOrPut("$id/$complete") {
        SONGS.firstOrNull { it.id == id }?.let { song ->
            val midi = song.file?.let { f -> context.assets.open("songs/$f.mid").use { it.readBytes() } }
            return@getOrPut if (complete) song.complete(midi) else song.simplified(midi)
        }
        val all = MidiFile.read(File(context.filesDir, mine.first { it.id == id }.file).readBytes())
        withFingers(if (complete) all else simplify(all, null))
    }

    // Músicas da pessoa

    private fun readSongs(): List<UserSong> = try {
        val a = JSONArray(prefs.getString("mine", null) ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it) }.map {
            UserSong(it.getString("id"), it.getString("title"), it.getString("file"), it.getString("cover"), it.optString("slot").ifEmpty { null })
        }.filter { File(context.filesDir, it.file).exists() }
    } catch (e: JSONException) {
        Log.w("Piano", "Lista de músicas ilegível", e)
        emptyList()
    }

    private fun saveSongs(list: List<UserSong>) {
        mine = list
        prefs.edit().putString("mine", JSONArray(list.map { s ->
            JSONObject().put("id", s.id).put("title", s.title).put("file", s.file).put("cover", s.cover).put("slot", s.slot ?: "")
        }).toString()).apply()
    }

    /** [cover] é "noite", "mar", "notas" ou "foto:arquivo". */
    fun addSong(title: String, score: Score, cover: String, slot: String?): UserSong {
        val id = "minha-" + UUID.randomUUID()
        File(context.filesDir, "$id.mid").writeBytes(MidiFile.write(score))
        val song = UserSong(id, title.trim().ifEmpty { "Minha música" }, "$id.mid", cover, slot)
        mine.filter { slot != null && it.slot == slot }.forEach { removeSong(it.id) }
        saveSongs(mine + song)
        return song
    }

    fun removeSong(id: String) {
        val s = mine.firstOrNull { it.id == id } ?: return
        File(context.filesDir, s.file).delete()
        if (s.cover.startsWith("foto:")) File(context.filesDir, s.cover.drop(5)).delete()
        scores.keys.removeAll { it.startsWith("$id/") }
        saveSongs(mine - s)
    }

    /** Copia a foto, reduzida, para dentro do app. */
    fun keepPhoto(uri: Uri): String? = try {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
        val sample = maxOf(1, Integer.highestOneBit(maxOf(1, minOf(size.outWidth / 900, size.outHeight / 400))))
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        bitmap?.let {
            val name = "capa-${UUID.randomUUID()}.jpg"
            File(context.filesDir, name).outputStream().use { out -> it.compress(Bitmap.CompressFormat.JPEG, 88, out) }
            "foto:$name"
        }
    } catch (e: Exception) {
        Log.w("Piano", "Imagem não abriu", e)
        null
    }

    fun photo(cover: String): Bitmap? = if (cover.startsWith("foto:")) BitmapFactory.decodeFile(File(context.filesDir, cover.drop(5)).path) else null

    companion object {
        fun lessonIds(level: Level) = LESSONS.filter { it.level == level }.map { it.id } + if (level == Level.ADVANCED) PIECE_LESSONS.map { it.first } else emptyList()
    }
}
