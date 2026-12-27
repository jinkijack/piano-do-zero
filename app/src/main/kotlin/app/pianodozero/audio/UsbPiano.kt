package app.pianodozero.audio

import android.content.Context
import android.content.pm.PackageManager
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Teclado ligado por cabo USB (ou Bluetooth MIDI já pareado). */
@Suppress("DEPRECATION") // as versões novas destas chamadas só existem a partir do Android 13
class UsbPiano(context: Context) {
    private val manager = if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_MIDI)) context.getSystemService(MidiManager::class.java) else null
    private val main = Handler(Looper.getMainLooper())
    private var device: MidiDevice? = null

    /** Nome do teclado conectado. */
    var name by mutableStateOf<String?>(null)
        private set
    var onKey: ((midi: Int, down: Boolean, velocity: Int, nanos: Long) -> Unit)? = null

    private val callback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(info: MidiDeviceInfo) = connect(info)
        override fun onDeviceRemoved(info: MidiDeviceInfo) { if (device?.info?.id == info.id) close() }
    }

    fun start() {
        manager ?: return
        manager.registerDeviceCallback(callback, main)
        manager.devices.forEach(::connect)
    }

    fun stop() { manager?.unregisterDeviceCallback(callback); close() }

    private fun close() { device?.close(); device = null; name = null }

    private fun connect(info: MidiDeviceInfo) {
        if (device != null || info.outputPortCount == 0) return
        manager?.openDevice(info, { d ->
            if (d == null) return@openDevice
            if (device != null) { d.close(); return@openDevice }
            val port = d.openOutputPort(info.ports.first { it.type == MidiDeviceInfo.PortInfo.TYPE_OUTPUT }.portNumber)
            if (port == null) { d.close(); return@openDevice }
            device = d
            name = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "Teclado"
            port.connect(receiver)
        }, main)
    }

    private val receiver = object : MidiReceiver() {
        private var status = 0
        private var first = -1
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            for (i in offset until offset + count) {
                val b = msg[i].toInt() and 255
                if (b >= 0xF8) continue // relógio, no meio de outras mensagens
                if (b >= 0x80) { status = b; first = -1; continue }
                val kind = status and 0xF0
                if (kind == 0xC0 || kind == 0xD0 || status >= 0xF0 || status == 0) continue
                if (first < 0) { first = b; continue }
                val key = first
                first = -1
                if (kind == 0x90 || kind == 0x80) {
                    val down = kind == 0x90 && b > 0
                    val at = if (timestamp > 0) timestamp else System.nanoTime()
                    main.post { onKey?.invoke(key, down, b, at) }
                }
            }
        }
    }
}
