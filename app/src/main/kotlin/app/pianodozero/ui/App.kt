package app.pianodozero.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import app.pianodozero.AppState
import app.pianodozero.Screen
import app.pianodozero.Tab

@Composable
fun App(app: AppState) = Box(Modifier.fillMaxSize().background(C.laca)) {
    val s = app.screen
    key(s) {
        when (s) {
            Screen.Welcome -> Welcome(app)
            Screen.PickLevel -> PickLevel(app)
            Screen.PickPiano -> PickPiano(app)
            Screen.MicIntro -> MicIntro(app)
            Screen.Usb -> UsbScreen(app)
            Screen.SoundTest -> SoundTest(app)
            is Screen.Home -> when (s.tab) {
                Tab.LESSONS -> LessonsTab(app)
                Tab.SONGS -> SongsTab(app)
                Tab.PROGRESS -> ProgressTab(app)
                Tab.SETTINGS -> SettingsTab(app)
            }
            is Screen.Before -> BeforeScreen(app, s.lesson)
            is Screen.Find -> FindScreen(app, s.lesson)
            is Screen.Song -> SongScreen(app, s.id)
            Screen.Expedition -> ExpeditionScreen(app)
            is Screen.Add -> AddScreen(app, s.slot)
            is Screen.Review -> ReviewScreen(app, s)
            is Screen.Play -> PracticeScreen(app, s.plan)
            is Screen.Done -> DoneScreen(app, s)
            Screen.PracticeSettings -> PracticeSettingsScreen(app)
            Screen.Credits -> CreditsScreen(app)
        }
    }
}
