package app.pianodozero

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.pianodozero.audio.Engine
import app.pianodozero.audio.Mic
import app.pianodozero.audio.UsbPiano
import app.pianodozero.core.*
import app.pianodozero.ui.App
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val TALL = "w412dp-h892dp-port-xhdpi"
private const val WIDE = "w892dp-h412dp-land-xhdpi"

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = TALL)
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var app: AppState

    private fun open(screen: Screen? = null, setup: Store.() -> Unit = { update { copy(ready = true) } }) {
        rule.mainClock.autoAdvance = false
        val a = rule.activity
        app = AppState(a, Store(a).apply(setup), Engine(a), Mic(a), UsbPiano(a))
        if (screen != null) app.go(screen)
        rule.setContent { App(app) }
        tick()
    }
    private fun tick(ms: Long = 200) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle(); rule.mainClock.advanceTimeBy(50); rule.waitForIdle() }
    private fun live(ms: Int) = repeat(ms / 20) { Thread.sleep(20); rule.mainClock.advanceTimeBy(20) }
    private fun shot(name: String) = rule.onRoot().captureRoboImage("build/telas/$name.png")
    private fun tap(text: String) { rule.onAllNodesWithText(text).onFirst().performScrollToIfNeeded().performClick(); tick() }
    private fun SemanticsNodeInteraction.performScrollToIfNeeded() = apply { if (!isDisplayed()) performScrollTo() }

    @Test fun entrada() {
        open(setup = {})
        shot("01-boas-vindas"); tap("Começar"); shot("02-nivel"); tap("Toco um pouco"); tap("Continuar"); shot("03-instrumento")
        tap("Continuar"); shot("04-microfone"); tap("Agora não"); shot("05-licoes-medio")
        assertEquals(Level.MEDIUM, app.store.settings.level); assertTrue(app.store.settings.ready)
    }

    @Test fun abas() {
        open(setup = {
            update { copy(ready = true) }; listOf("grupos", "do", "sete").forEach(::lessonDone); addTime(1500); addConfusions(mapOf(Confusion(64, 65) to 3))
            songPlayed("surpresa/simples", 92)
        })
        shot("07-licoes"); tap("Músicas"); shot("21-musicas"); tap("Avançado"); shot("24-avancado")
        tap("Progresso"); shot("28-progresso"); tap("Ajustes"); shot("29-ajustes")
        app.go(Screen.PracticeSettings); tick(); shot("11-ajustes-pratica"); app.back(); app.go(Screen.Credits); tick(); shot("creditos")
    }

    @Test fun licaoEMusica() {
        open(Screen.Before("ode1")); shot("10-antes"); app.go(Screen.Before("acordes2")); tick(); shot("10b-duas-maos")
        for (id in listOf("ode", "elisa", "clair")) { app.go(Screen.Song(id)); tick(); shot("41-$id") }
        tap("Completa"); shot("41-clair-completa")
        val p = Practice(LESSONS.first { it.id == "ode1" }.score!!, Mode.WAIT)
        for (n in p.notes) { p.tick(5.0); if (n.start in 4.0..6.0) p.press(65 + 1); p.press(n.midi) }
        app.go(Screen.Done(app.planLesson("ode1", Mode.WAIT), p.result())); tick(); shot("20-resultado")
    }

    @Test fun expeditionEImportacao() {
        open(Screen.Expedition); shot("25-expedition"); app.go(Screen.Add(null)); tick(); shot("26-adicionar")
        app.go(Screen.Review(SONGS[0].complete(null), "Minha música", "Lumière")); tick(); shot("27-revisao")
        tap("Salvar nas minhas músicas"); shot("56-lumiere")
        assertEquals(Screen.Song(app.store.mine.single().id), app.screen)
        app.back(); tick(); shot("25b-expedition-pronta")
        // Reabre do disco: a música continua lá e tem as duas versões.
        val again = Store(rule.activity); assertEquals("Lumière", again.mine.single().slot)
        assertTrue(again.score(again.mine[0].id, false).notes.size < again.score(again.mine[0].id, true).notes.size)
        app.store.removeSong(app.store.mine[0].id); assertEquals(0, Store(rule.activity).mine.size)
    }

    private fun play(plan: Plan, name: String, view: View = View.STEPS, act: () -> Unit = {}) {
        open(Screen.Play(plan)) { update { copy(ready = true, view = view, countIn = false) } }
        live(2500); act(); shot(name)
    }

    @Test @Config(qualifiers = WIDE) fun passoAPasso() = play(Plan("Ode à Alegria, frase 1", LESSONS.first { it.id == "ode1" }.score!!, Mode.WAIT, Origin.OfLesson("ode1")), "13-esperando") {
        app.listener!!(62, true, System.nanoTime(), Source.USB, null); tick(50); shot("14-errada")
        app.listener!!(64, true, System.nanoTime(), Source.USB, null); tick(50); shot("15-certa"); live(700)
        rule.onNodeWithContentDescription("Pausar e ajustar").performClick(); tick(); shot("70b-tempo-passo")
        val before = app.live!!; tap("Mais ajustes da prática"); assertEquals(Screen.PracticeSettings, app.screen); tap("Salvar ajustes")
        assertTrue(app.live === before && before.paused, "a prática continua de onde parou"); shot("35-pausa"); tap("Continuar")
    }
    @Test @Config(qualifiers = WIDE) fun duasMaos() = play(Plan("Ode à Alegria", SONGS[0].complete(null), Mode.WAIT, Origin.OfSong("ode", true)), "33-duas-maos")
    @Test @Config(qualifiers = WIDE) fun cascata() = play(Plan("Ode à Alegria", SONGS[0].complete(null), Mode.WAIT, Origin.OfSong("ode", true)), "61-cascata", View.CASCADE) {
        shot("61a"); rule.onNodeWithContentDescription("Pausar").performClick(); tick(); shot("69-cascata-pausa"); tap("Tempo 60%"); shot("70-tempo"); tap("Pronto")
    }
    @Test @Config(qualifiers = WIDE) fun partitura() = play(app_plan("clave"), "34-partitura", View.SCORE)
    @Test @Config(qualifiers = WIDE) fun partituraDuasMaos() = play(Plan("Para Elisa", Store(rule.activity).score("elisa", true), Mode.WAIT, Origin.OfSong("elisa", true)), "34b-elisa", View.SCORE) {
        repeat(9) { for (m in listOf(76, 75, 76, 75, 76, 71, 74, 72)) { app.listener?.invoke(m, true, System.nanoTime(), Source.USB, null); live(60) }; live(100) }
    }
    @Test @Config(qualifiers = WIDE) fun cascataClair() = play(Plan("Clair de Lune", Store(rule.activity).score("clair", true).slice(180.0, 230.0), Mode.WAIT, Origin.OfSong("clair", true)), "61b-clair", View.CASCADE)
    @Test @Config(qualifiers = WIDE) fun achar() { open(Screen.Find("grupos")); shot("31-achar"); app.listener!!(60, true, 0, Source.USB, null); tick(50); shot("31b-errou"); app.go(Screen.SoundTest); tick(); shot("05-teste") }

    private fun app_plan(id: String) = LESSONS.first { it.id == id }.let { Plan(it.title, it.score!!, Mode.WAIT, Origin.OfLesson(id), view = View.SCORE) }
}
