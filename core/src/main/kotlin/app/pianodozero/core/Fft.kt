package app.pianodozero.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** FFT radix-2 com janela de Hann. [size] é potência de 2. */
class Fft(val size: Int) {
    private val cosT = FloatArray(size / 2) { cos(2 * PI * it / size).toFloat() }
    private val sinT = FloatArray(size / 2) { sin(2 * PI * it / size).toFloat() }
    private val window = FloatArray(size) { (0.5 - 0.5 * cos(2 * PI * it / size)).toFloat() }
    private val re = FloatArray(size)
    private val im = FloatArray(size)

    /** Módulo do espectro de [size] amostras que começam em [at] num buffer circular. */
    fun magnitudes(ring: FloatArray, at: Long, out: FloatArray) {
        for (i in 0 until size) {
            re[i] = ring[Math.floorMod(at + i, ring.size.toLong()).toInt()] * window[i]
            im[i] = 0f
        }
        var j = 0
        for (i in 1 until size) {
            var bit = size shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j or bit
            if (i < j) { val t = re[i]; re[i] = re[j]; re[j] = t }
        }
        var len = 2
        while (len <= size) {
            val half = len / 2
            val step = size / len
            var i = 0
            while (i < size) {
                for (k in 0 until half) {
                    val c = cosT[k * step]
                    val s = sinT[k * step]
                    val b = i + k + half
                    val xr = re[b] * c + im[b] * s
                    val xi = im[b] * c - re[b] * s
                    re[b] = re[i + k] - xr
                    im[b] = im[i + k] - xi
                    re[i + k] += xr
                    im[i + k] += xi
                }
                i += len
            }
            len = len shl 1
        }
        val g = 4f / size
        for (k in out.indices) out[k] = sqrt(re[k] * re[k] + im[k] * im[k]) * g
    }
}
