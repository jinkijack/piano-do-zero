package app.pianodozero.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import app.pianodozero.core.Detector
import app.pianodozero.core.Heard
import kotlin.concurrent.thread

/** Microfone ligado ao [Detector]. O som é analisado aqui e descartado. */
class Mic(private val context: Context) {
    val detector = Detector(RATE)
    /** Chamado na thread da tela, com o instante em que a tecla soou. */
    var onHeard: ((Heard, Long) -> Unit)? = null

    @Volatile private var running = false
    private var worker: Thread? = null
    private val main = Handler(Looper.getMainLooper())

    val allowed get() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun start(): Boolean {
        if (running) return true
        if (!allowed) return false
        val record = open() ?: return false
        running = true
        detector.reset()
        worker = thread(name = "piano-mic") { loop(record) }
        return true
    }

    fun stop() {
        running = false
        worker?.join(500)
        worker = null
    }

    @SuppressLint("MissingPermission")
    private fun open(): AudioRecord? {
        val raw = context.getSystemService(AudioManager::class.java)?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        // Sem processamento é melhor; senão, a fonte de voz sem cancelamento de ruído.
        val sources = listOfNotNull(MediaRecorder.AudioSource.UNPROCESSED.takeIf { raw }, MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
        val size = AudioRecord.getMinBufferSize(RATE * 2, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        for (s in sources) {
            try {
                val r = AudioRecord(s, RATE * 2, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(size, 8192) * 2)
                if (r.state == AudioRecord.STATE_INITIALIZED) {
                    r.startRecording()
                    if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) return r
                }
                r.release()
            } catch (e: Exception) {
                Log.w("Piano", "Microfone $s não abriu", e)
            }
        }
        return null
    }

    private fun loop(record: AudioRecord) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val block = ShortArray(882) // 20 ms
        val pcm = FloatArray(882)
        val half = Resampler(RATE * 2, RATE)
        val stamp = AudioTimestamp()
        var fed = 0L
        while (running) {
            val n = record.read(block, 0, block.size)
            if (n < 0) { Log.w("Piano", "Microfone parou: $n"); break }
            for (i in 0 until n) pcm[i] = block[i] / 32768f
            val x = half.run(pcm, n)
            fed += half.count
            val exact = record.getTimestamp(stamp, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS
            val now = System.nanoTime()
            detector.process(x, half.count) { h ->
                val at = if (exact) stamp.nanoTime + (h.frame * 2 - stamp.framePosition) * 500_000_000L / RATE
                else now - (fed - h.frame) * 1_000_000_000L / RATE
                main.post { onHeard?.invoke(h, at) }
            }
        }
        running = false
        try { record.stop() } catch (_: IllegalStateException) {}
        record.release()
    }

    companion object { const val RATE = 22050 }
}
