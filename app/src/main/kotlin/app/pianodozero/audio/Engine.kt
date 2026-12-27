package app.pianodozero.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Process
import android.util.Log
import app.pianodozero.core.Mixer
import app.pianodozero.core.Sample
import app.pianodozero.core.Score
import kotlin.concurrent.thread

/** Saída de som em baixa latência. O relógio da música é o que o alto-falante já tocou. */
class Engine(private val context: Context) : Sound {
    private val rate = (context.getSystemService(AudioManager::class.java)
        ?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48000).coerceIn(22050, 96000)
    private val mixer = Mixer(rate)
    @Volatile private var running = false
    private var worker: Thread? = null

    // Quadro que está saindo do alto-falante em um instante conhecido.
    @Volatile private var anchor = Anchor(0.0, System.nanoTime())
    private class Anchor(val frame: Double, val nanos: Long)

    var volume: Float
        get() = mixer.volume
        set(v) { mixer.volume = v }

    /** Carrega as gravações do piano uma vez, fora da tela. */
    fun load() {
        if (mixer.samples.isNotEmpty()) return
        thread(name = "piano-samples") {
            val loaded = ArrayList<Sample>()
            for (file in context.assets.list("piano").orEmpty().sortedBy { Math.abs(it.substringBefore('.').toInt() - 66) }) {
                try {
                    context.assets.openFd("piano/$file").use { fd ->
                        Decoder.mono(fd) { rate, pcm -> loaded += Sample(file.substringBefore('.').toInt(), rate, pcm) }
                    }
                    mixer.samples = ArrayList(loaded) // já dá para tocar com as primeiras
                } catch (e: Exception) {
                    Log.w("Piano", "Não abriu $file", e)
                }
            }
        }
    }

    fun start() {
        if (running) return
        running = true
        worker = thread(name = "piano-out") { loop() }
    }

    fun stop() {
        running = false
        worker?.join(500)
        worker = null
    }

    private fun loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val format = AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(format)
                .setBufferSizeInBytes(maxOf(min, 1024 * 4))
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        } catch (e: Exception) {
            Log.e("Piano", "Sem saída de som", e)
            running = false
            return
        }
        val base = mixer.frames
        var written = 0L
        val block = FloatArray(256)
        val stamp = AudioTimestamp()
        var next = 0
        track.play()
        while (running) {
            mixer.render(block)
            if (track.write(block, 0, block.size, AudioTrack.WRITE_BLOCKING) < 0) break
            written += block.size
            if (--next <= 0) { // confere o relógio do aparelho umas dez vezes por segundo
                next = rate / block.size / 10
                anchor = if (track.getTimestamp(stamp) && stamp.framePosition > 0) Anchor(base + stamp.framePosition.toDouble(), stamp.nanoTime)
                else Anchor(base + maxOf(0.0, written - min / 4.0), System.nanoTime())
            }
        }
        track.pause()
        track.release()
    }

    override fun beatAt(nanos: Long): Double {
        val a = anchor
        return mixer.beatAt(a.frame + (nanos - a.nanos) * rate / 1e9)
    }

    override fun play(score: Score, bpm: Double, from: Double, audible: Boolean, clicks: Boolean) = mixer.play(score, bpm, from, audible, clicks)
    override fun pause() = mixer.pause()
    override fun resume() = mixer.resume()
    override fun seek(beat: Double) = mixer.seek(beat)
    override fun setBpm(bpm: Double) = mixer.setBpm(bpm)
    override fun setClicks(on: Boolean) = mixer.setClicks(on)
    override fun noteOn(midi: Int) = mixer.noteOn(midi)
    override fun noteOff(midi: Int) = mixer.noteOff(midi)
}
