package app.pianodozero

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.pianodozero.audio.Engine
import app.pianodozero.audio.Mic
import app.pianodozero.audio.UsbPiano
import app.pianodozero.ui.App

class MainActivity : ComponentActivity() {
    private lateinit var state: AppState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        state = AppState(this, Store(this), Engine(this), Mic(this), UsbPiano(this))
        state.engine.load()
        setContent {
            val screen = state.screen
            LaunchedEffect(screen.wide) {
                requestedOrientation = if (screen.wide) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (screen.wide) {
                    bars.hide(WindowInsetsCompat.Type.systemBars())
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) // ninguém toca na tela enquanto toca piano
                } else {
                    bars.show(WindowInsetsCompat.Type.systemBars())
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            BackHandler(state.stack.size > 1) { state.back() }
            App(state)
        }
    }

    override fun onStart() { super.onStart(); state.engine.start(); state.usb.start() }

    override fun onStop() {
        super.onStop()
        state.mic.stop()
        state.engine.stop()
        state.usb.stop()
    }
}
