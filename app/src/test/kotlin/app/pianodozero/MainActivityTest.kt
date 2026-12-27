package app.pianodozero

import android.content.pm.ActivityInfo
import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import app.pianodozero.audio.Engine
import app.pianodozero.audio.Mic
import app.pianodozero.audio.UsbPiano
import app.pianodozero.core.MidiFile
import app.pianodozero.core.SONGS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h892dp-port-xhdpi")
class MainActivityTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun `abre, vai para o segundo plano, volta e deita a tela no teste de som`() {
        rule.onNodeWithText("Começar").performClick(); rule.onNodeWithText("Continuar").performClick(); rule.onNodeWithText("Continuar").performClick()
        rule.onNodeWithText("Deixe o app ouvir o piano").assertExists()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, rule.activity.requestedOrientation)
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.onNodeWithText("Deixe o app ouvir o piano").assertExists()
        rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText("Qual é o seu instrumento?").assertExists()
    }

    /** O leitor trabalha em outra thread e devolve o resultado na da tela. */
    private fun waitFor(done: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!done()) { check(System.nanoTime() < end) { "demorou demais" }; Thread.sleep(20); rule.activityRule.scenario.onActivity { shadowOf(android.os.Looper.getMainLooper()).idle() } }
    }

    @Test fun `importa um MIDI e recusa um arquivo que nao e`() {
        val a = rule.activity
        val app = AppState(a, Store(a), Engine(a), Mic(a), UsbPiano(a))
        val song = SONGS[0].complete(null)
        val good = Uri.parse("content://teste/ode.mid"); val bad = Uri.parse("content://teste/foto.mid")
        shadowOf(a.contentResolver).registerInputStream(good, ByteArrayInputStream(MidiFile.write(song)))
        shadowOf(a.contentResolver).registerInputStream(bad, ByteArrayInputStream(ByteArray(500) { 7 }))
        val scope = CoroutineScope(Dispatchers.Main)
        app.importMidi(scope, good, "Lumière")
        waitFor { app.screen is Screen.Review }
        val r = assertIs<Screen.Review>(app.screen)
        assertEquals("Lumière", r.title); assertEquals(song.notes.size, r.score.notes.size)
        app.importMidi(scope, bad, null)
        waitFor { app.importError != null }
        assertNotNull(app.importError); println("erro mostrado: ${app.importError}")
    }
}
