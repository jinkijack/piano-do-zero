package app.pianodozero.audio

import app.pianodozero.core.Score

/** O que a prática precisa do som. A tela usa [Engine]; os testes usam um relógio falso. */
interface Sound {
    fun play(score: Score, bpm: Double, from: Double, audible: Boolean, clicks: Boolean)
    fun pause()
    fun resume()
    fun seek(beat: Double)
    fun setBpm(bpm: Double)
    fun setClicks(on: Boolean)
    /** Batida que sai do alto-falante no instante [nanos] (System.nanoTime). */
    fun beatAt(nanos: Long): Double
    fun noteOn(midi: Int)
    fun noteOff(midi: Int)
}
