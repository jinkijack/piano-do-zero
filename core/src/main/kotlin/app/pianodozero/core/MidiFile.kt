package app.pianodozero.core

import java.io.ByteArrayOutputStream

class MidiException(message: String) : Exception(message)

/** Lê e grava arquivos MIDI padrão (.mid). */
object MidiFile {
    private class Raw(val midi: Int, val start: Double, val end: Double, val track: Int)

    fun read(bytes: ByteArray): Score {
        val r = Reader(bytes)
        if (bytes.size < 14 || r.text(4) != "MThd") throw MidiException("Este arquivo não é um MIDI.")
        val header = r.int32()
        r.int16()
        val tracks = r.int16()
        val division = r.int16()
        r.pos = 8 + header
        if (division and 0x8000 != 0 || division == 0) throw MidiException("Este tipo de MIDI (SMPTE) não é aceito.")
        val raws = mutableListOf<Raw>()
        var tempo: Double? = null
        var bar: Double? = null
        for (t in 0 until tracks) {
            if (r.pos + 8 > bytes.size) break
            val id = r.text(4)
            val size = r.int32()
            val stop = minOf(bytes.size, r.pos + size)
            if (size < 0) throw MidiException("O arquivo MIDI está danificado.")
            if (id == "MTrk") {
                var tick = 0L
                var status = 0
                val open = HashMap<Int, ArrayDeque<Long>>()
                fun close(key: Int) {
                    val from = open[key]?.removeFirstOrNull() ?: return
                    raws += Raw(key and 127, from.toDouble() / division, tick.toDouble() / division, t * 16 + (key shr 7))
                }
                while (r.pos < stop) {
                    tick += r.varLen()
                    val first = r.byte()
                    if (first == 0xFF) {
                        val type = r.byte()
                        val len = r.varLen().toInt()
                        val at = r.pos
                        if (type == 0x51 && len == 3 && tempo == null)
                            tempo = 6e7 / ((r.byte() shl 16) or (r.byte() shl 8) or r.byte())
                        if (type == 0x58 && len >= 2 && bar == null) bar = r.byte() * 4.0 / (1 shl r.byte())
                        r.pos = at + len
                        continue
                    }
                    if (first == 0xF0 || first == 0xF7) { r.pos += r.varLen().toInt(); continue }
                    val data = if (first and 0x80 != 0) { status = first; r.byte() } else first
                    if (status == 0) throw MidiException("O arquivo MIDI está danificado.")
                    val kind = status and 0xF0
                    val second = if (kind == 0xC0 || kind == 0xD0) 0 else r.byte()
                    val channel = status and 0x0F
                    if (channel == 9) continue // percussão
                    val key = (channel shl 7) or data
                    if (kind == 0x90 && second > 0) open.getOrPut(key) { ArrayDeque() }.addLast(tick)
                    else if (kind == 0x80 || kind == 0x90) close(key)
                }
                open.keys.toList().forEach { while (open[it]!!.isNotEmpty()) close(it) }
            }
            r.pos = stop
        }
        val good = raws.filter { it.end > it.start && it.midi in LOWEST..HIGHEST }
        if (good.isEmpty()) throw MidiException("Este MIDI não tem notas de piano.")
        // Duas faixas ou mais: a de notas mais graves, em média, é a mão esquerda.
        val byTrack = good.groupBy { it.track }.mapValues { (_, n) -> n.map { it.midi }.average() }
        val split = if (byTrack.size >= 2) (byTrack.values.max() + byTrack.values.min()) / 2 else null
        val notes = good.map {
            val left = if (split != null) byTrack.getValue(it.track) < split else it.midi < MIDDLE_C
            Note(it.midi, it.start, it.end - it.start, hand = if (left) Hand.LEFT else Hand.RIGHT)
        }.distinctBy { it.midi to Math.round(it.start * 48) }
        return Score(notes, (tempo ?: 120.0).coerceIn(20.0, 300.0), bar?.takeIf { it in 0.5..12.0 } ?: 4.0)
    }

    fun write(score: Score): ByteArray {
        val out = ByteArrayOutputStream()
        fun int(v: Int, n: Int) { for (i in n - 1 downTo 0) out.write(v shr (8 * i)) }
        fun chunk(id: String, body: ByteArray) { out.write(id.toByteArray()); int(body.size, 4); out.write(body) }
        fun track(events: List<Triple<Long, Int, ByteArray>>): ByteArray {
            val b = ByteArrayOutputStream()
            var last = 0L
            for ((tick, _, data) in events.sortedWith(compareBy({ it.first }, { it.second }))) {
                var d = tick - last
                last = tick
                val stack = mutableListOf((d and 127).toInt())
                while (true) { d = d shr 7; if (d == 0L) break; stack += (d and 127).toInt() or 128 }
                stack.reversed().forEach(b::write)
                b.write(data)
            }
            b.write(byteArrayOf(0, -1, 0x2F, 0))
            return b.toByteArray()
        }
        val q = 480
        out.write("MThd".toByteArray()); int(6, 4); int(1, 2); int(3, 2); int(q, 2)
        val us = (6e7 / score.bpm).toInt()
        chunk("MTrk", track(listOf(Triple(0L, 0, byteArrayOf(-1, 0x51, 3, (us shr 16).toByte(), (us shr 8).toByte(), us.toByte())))))
        for ((channel, hand) in listOf(Hand.RIGHT, Hand.LEFT).withIndex()) {
            chunk("MTrk", track(score.notes.filter { it.hand == hand }.flatMap {
                val on = Math.round(it.start * q)
                listOf(
                    Triple(on, 1, byteArrayOf((0x90 or channel).toByte(), it.midi.toByte(), 80)),
                    Triple(maxOf(on + 1, Math.round(it.end * q)), 0, byteArrayOf((0x80 or channel).toByte(), it.midi.toByte(), 0)),
                )
            }))
        }
        return out.toByteArray()
    }

    private class Reader(val b: ByteArray) {
        var pos = 0
        fun byte(): Int {
            if (pos >= b.size) throw MidiException("O arquivo MIDI está incompleto.")
            return b[pos++].toInt() and 0xFF
        }
        fun int16() = (byte() shl 8) or byte()
        fun int32() = (int16() shl 16) or int16()
        fun text(n: Int) = String(CharArray(n) { byte().toChar() })
        fun varLen(): Long {
            var v = 0L
            repeat(4) {
                val x = byte()
                v = (v shl 7) or (x and 127).toLong()
                if (x < 128) return v
            }
            return v
        }
    }
}
