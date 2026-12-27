package app.pianodozero.audio

import android.content.res.AssetFileDescriptor
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.IOException

/** Abre qualquer áudio que o celular conheça (MP3, WAV, FLAC, OGG, M4A) como mono. */
object Decoder {
    /** Entrega blocos de áudio e, junto, quanto do arquivo já foi lido (0 a 1). Pare devolvendo false. */
    fun stream(fd: AssetFileDescriptor, block: (rate: Int, pcm: FloatArray, count: Int, done: Float) -> Boolean) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            if (fd.declaredLength < 0) extractor.setDataSource(fd.fileDescriptor)
            else extractor.setDataSource(fd.fileDescriptor, fd.startOffset, fd.declaredLength)
            val index = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("Arquivo sem áudio")
            extractor.selectTrack(index)
            val input = extractor.getTrackFormat(index)
            val length = if (input.containsKey(MediaFormat.KEY_DURATION)) input.getLong(MediaFormat.KEY_DURATION) else 0L
            codec = MediaCodec.createDecoderByType(input.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(input, null, null, 0)
            codec.start()
            var rate = input.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = input.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var float = false
            val info = MediaCodec.BufferInfo()
            var sent = false
            var mono = FloatArray(0)
            while (true) {
                if (!sent) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val size = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (size < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); sent = true }
                        else { codec.queueInputBuffer(i, 0, size, extractor.sampleTime, 0); extractor.advance() }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = codec.outputFormat
                    rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    float = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                }
                if (o < 0) continue
                val data = codec.getOutputBuffer(o)!!
                data.position(info.offset)
                data.limit(info.offset + info.size)
                data.order(java.nio.ByteOrder.nativeOrder())
                val count = info.size / (if (float) 4 else 2) / channels
                if (mono.size < count) mono = FloatArray(count)
                if (float) {
                    val b = data.asFloatBuffer()
                    for (k in 0 until count) { var x = 0f; repeat(channels) { x += b.get() }; mono[k] = x / channels }
                } else {
                    val b = data.asShortBuffer()
                    for (k in 0 until count) { var x = 0f; repeat(channels) { x += b.get() }; mono[k] = x / channels / 32768f }
                }
                codec.releaseOutputBuffer(o, false)
                val done = if (length > 0) (info.presentationTimeUs.toFloat() / length).coerceIn(0f, 1f) else 0f
                if (count > 0 && !block(rate, mono, count, done)) return
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        } finally {
            try { codec?.stop() } catch (_: IllegalStateException) {}
            codec?.release()
            extractor.release()
        }
    }

    fun mono(fd: AssetFileDescriptor, result: (rate: Int, pcm: FloatArray) -> Unit) {
        var all = FloatArray(1 shl 17)
        var size = 0
        var hz = 44100
        stream(fd) { rate, pcm, count, _ ->
            hz = rate
            if (size + count > all.size) all = all.copyOf(maxOf(all.size * 2, size + count))
            pcm.copyInto(all, size, 0, count)
            size += count
            true
        }
        result(hz, all.copyOf(size))
    }
}

/** Troca a taxa de amostragem aos poucos, com um filtro simples contra dobras de frequência. */
class Resampler(from: Int, private val to: Int) {
    private val step = from.toDouble() / to
    private var pos = 0.0
    private var last = 0f
    private var low1 = 0f
    private var low2 = 0f
    private val a = if (step <= 1.0) 1f else (1 - Math.exp(-2 * Math.PI * 0.42 / step)).toFloat()
    private var out = FloatArray(0)
    var count = 0
        private set

    fun run(x: FloatArray, n: Int): FloatArray {
        val need = (n / step).toInt() + 2
        if (out.size < need) out = FloatArray(need)
        count = 0
        for (i in 0 until n) {
            low1 += a * (x[i] - low1)
            low2 += a * (low1 - low2)
            while (pos < 1) { out[count++] = last + (low2 - last) * pos.toFloat(); pos += step }
            pos -= 1
            last = low2
        }
        return out
    }
}
