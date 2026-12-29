package app.pianodozero.ui

import android.Manifest
import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.pianodozero.AppState
import app.pianodozero.Hints
import app.pianodozero.Instrument
import app.pianodozero.Origin
import app.pianodozero.Plan
import app.pianodozero.Reminder
import app.pianodozero.Screen
import app.pianodozero.Store
import app.pianodozero.Tab
import app.pianodozero.View
import app.pianodozero.core.Coach
import app.pianodozero.core.EXPEDITION
import app.pianodozero.core.EXPEDITION_COMPOSER
import app.pianodozero.core.Hand
import app.pianodozero.core.LESSONS
import app.pianodozero.core.Level
import app.pianodozero.core.Mode
import app.pianodozero.core.Naming
import app.pianodozero.core.PIECE_LESSONS
import app.pianodozero.core.SONGS
import app.pianodozero.core.confusionDrill
import app.pianodozero.core.joinNames
import app.pianodozero.core.noteName
import app.pianodozero.core.simplify
import app.pianodozero.core.versionText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

// Entrada

@Composable
fun Welcome(app: AppState) = Column(Modifier.fillMaxSize().background(C.laca).windowInsetsPadding(WindowInsets.safeDrawing)) {
    Column(Modifier.weight(1f).padding(24.dp, 32.dp, 24.dp, 0.dp), Arrangement.spacedBy(12.dp)) {
        Txt("Piano do zero", T.strong, C.latao)
        Title("Toque no seu piano. O app escuta e mostra a próxima tecla.")
        Txt("Não precisa saber nada de música, nem ligar cabos.", color = C.rosa)
    }
    Column(Modifier.padding(horizontal = 24.dp)) {
        Canvas(Modifier.fillMaxWidth().height(56.dp)) {
            val p = Path()
            for (i in 0..200) {
                val u = i / 200f
                val y = size.height / 2 + sin(u * 26 * PI).toFloat() * exp(-((u - 0.5f) * 4.2f).let { it * it }) * size.height * 0.45f
                if (i == 0) p.moveTo(0f, y) else p.lineTo(u * size.width, y)
            }
            drawPath(p, C.latao, style = Stroke(3.dp.toPx()))
        }
        Txt("Ouvi: Mi", T.small, C.latao, Modifier.padding(bottom = 12.dp))
    }
    Keyboard(60..72, mapOf(64 to KeyMark(C.acerto, "✓"), 65 to KeyMark(C.latao, finger = 4)), Naming.DO_RE_MI, Modifier.fillMaxWidth().height(230.dp))
    MainButton("Começar", Modifier.padding(24.dp)) { app.go(Screen.PickLevel) }
}

private val LEVEL_TEXT = listOf(
    Triple(Level.BEGINNER, "Nunca toquei", "Começa achando o Dó e tocando com uma mão."),
    Triple(Level.MEDIUM, "Toco um pouco", "Duas mãos, acordes e primeiras partituras."),
    Triple(Level.ADVANCED, "Toco bem", "Peças completas, pedal e independência das mãos."),
)

@Composable
private fun <V> Choices(options: List<Triple<V, String, String>>, value: V, set: (V) -> Unit) {
    for ((v, name, about) in options) Card(chosen = v == value, onClick = { set(v) }, selectable = true) {
        Txt(name, T.small, if (v == value) C.laca else C.marfim)
        Txt(about, T.body, if (v == value) C.ebano else C.rosa)
    }
}

@Composable
fun PickLevel(app: AppState) {
    val ready = app.store.settings.ready
    Page(app::back, bottom = { MainButton(if (ready) "Salvar" else "Continuar") { if (ready) app.back() else app.go(Screen.PickPiano) } }) {
        Title("Quanto você já toca?")
        Txt("Dá para mudar depois.", color = C.rosa)
        Choices(LEVEL_TEXT, app.store.settings.level) { v -> app.store.update { copy(level = v) } }
    }
}

@Composable
fun PickPiano(app: AppState) {
    val ready = app.store.settings.ready
    val s = app.store.settings
    Page(app::back, bottom = {
        MainButton("Continuar") {
            if (s.instrument == Instrument.USB) app.go(Screen.Usb) else if (ready && app.mic.allowed) app.back() else app.go(Screen.MicIntro)
        }
    }) {
        Title("Qual é o seu instrumento?")
        Choices(
            listOf(
                Triple(Instrument.ACOUSTIC, "Piano acústico", "O app escuta pelo microfone."),
                Triple(Instrument.SPEAKER, "Teclado com alto-falante", "O app escuta pelo microfone. Deixe o volume no médio."),
                Triple(Instrument.USB, "Teclado com cabo USB", "Mais preciso: as notas chegam direto pelo cabo."),
            ), s.instrument,
        ) { v -> app.store.update { copy(instrument = v) } }
    }
}

@Composable
fun MicIntro(app: AppState) {
    val context = LocalContext.current
    var refused by remember { mutableStateOf(false) }
    fun next() { if (app.store.settings.ready) app.swap(Screen.SoundTest) else app.go(Screen.SoundTest) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) next() else refused = true }
    Page(app::back, bottom = {
        if (refused) MainButton("Abrir ajustes do celular") {
            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null)))
        } else MainButton("Permitir microfone") { if (app.mic.allowed) next() else ask.launch(Manifest.permission.RECORD_AUDIO) }
        SideButton("Agora não") { if (app.store.settings.ready) app.back() else { app.store.update { copy(ready = true) }; app.home(Tab.LESSONS) } }
    }) {
        Title("Deixe o app ouvir o piano")
        Txt("O microfone reconhece as notas que você toca. O som é analisado no celular e não é gravado nem enviado.", color = C.rosa)
        if (refused) Card { Txt("O microfone não foi liberado", T.strong); Txt("Você pode liberar nos ajustes do celular, em Permissões. Sem ele, toque nas teclas da tela.", color = C.rosa) }
        Gap(8.dp)
        Card { Txt("Onde deixar o celular", T.strong); Txt("Em pé na estante de partitura, com a tela virada para você. Longe de TV e ventilador.", color = C.rosa) }
    }
}

@Composable
fun UsbScreen(app: AppState) {
    var heard by remember { mutableStateOf<Int?>(null) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        app.listener = { m, down, _, _, _ -> if (down) heard = m }
        onDispose { app.listener = null }
    }
    val name = app.usb.name
    Page(app::back, "Teclado com cabo USB", bottom = {
        MainButton("Continuar", enabled = name != null) { app.store.update { copy(ready = true) }; app.home(Tab.LESSONS) }
        SideButton("Usar o microfone") { app.store.update { copy(instrument = Instrument.SPEAKER) }; app.go(Screen.MicIntro) }
    }) {
        Title("Ligue o teclado no celular")
        Txt("Use o cabo USB do teclado e, se precisar, um adaptador para a entrada do celular. Depois, ligue o teclado.", color = C.rosa)
        Card {
            Txt(if (name == null) "Procurando o teclado…" else "Teclado conectado: $name", T.strong, if (name == null) C.rosa else C.latao)
            Txt(heard?.let { "Ouvi: ${noteName(it, app.store.settings.naming)}. Tudo certo." } ?: if (name == null) "Ele aparece aqui assim que for ligado." else "Toque uma tecla para testar.", color = C.rosa)
        }
    }
}

// Abas

@Composable
private fun Bar(app: AppState, now: Tab) = Row(Modifier.fillMaxWidth().background(C.fundo).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).height(76.dp)) {
    for ((t, ic) in Tab.entries.zip(listOf(Ic.BOOK, Ic.MUSIC, Ic.CHART, Ic.SETTINGS))) {
        val c = if (t == now) C.latao else C.rosa
        Column(Modifier.weight(1f).fillMaxHeight().selectable(t == now, role = Role.Tab) { app.home(t) }, Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Icon(ic, c)
            Txt(t.label, T.note, c, lines = 1)
        }
    }
}

@Composable
fun LessonsTab(app: AppState) {
    var level by rememberSaveable { mutableStateOf(app.store.settings.level) }
    val done = app.store.progress.lessons
    val next = app.store.nextLesson(level)
    val lessons = LESSONS.filter { it.level == level }
    Page(bar = { Bar(app, Tab.LESSONS) }) {
        Title("Suas lições")
        Segments(Level.entries.map { it to it.label }, level) { level = it }
        val l = lessons.firstOrNull { it.id == next }
        val piece = PIECE_LESSONS.firstOrNull { it.first == next }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.marfim).padding(20.dp), Arrangement.spacedBy(8.dp)) {
            Title(l?.title ?: piece?.second ?: "Nível completo", T.small, color = C.laca)
            Txt(l?.about ?: if (piece != null) "Uma peça inteira, no seu tempo." else "Agora é com as músicas, ou com o próximo nível.", color = C.ebano)
            MainButton(if (next == null) "Escolher uma música" else if (lessons.any { it.id in done }) "Continuar" else "Começar") { if (next == null) app.home(Tab.SONGS) else app.openLesson(next) }
        }
        for ((group, items) in lessons.groupBy { it.group }) {
            Title(group, T.strong, Modifier.padding(top = 4.dp), C.latao)
            for (i in items) if (i.id != next) LessonRow(i.title, i.id in done) { app.openLesson(i.id) }
        }
        if (level == Level.ADVANCED) {
            Title("Peças completas", T.strong, Modifier.padding(top = 4.dp), C.latao)
            for ((id, name) in PIECE_LESSONS) if (id != next) LessonRow(name, id in done) { app.openLesson(id) }
        }
    }
}

@Composable
private fun LessonRow(title: String, done: Boolean, open: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(C.painel).clickable(role = Role.Button, onClick = open).padding(16.dp, 10.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Txt(title, modifier = Modifier.weight(1f))
    if (done) Txt("Feita", T.note, C.latao)
}

private class SongLine(val id: String, val title: String, val by: String, val level: Level?)

@Composable
fun SongsTab(app: AppState) {
    var query by rememberSaveable { mutableStateOf("") }
    var level by rememberSaveable { mutableStateOf<Level?>(null) }
    fun plain(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()
    val mine = app.store.mine.map { SongLine(it.id, it.title, if (it.slot != null) "Expedition 33" else "Adicionada por você", null) }
    val all = SONGS.map { SongLine(it.id, it.title, it.composerShort, it.level) }
    val found = (if (level == null) mine + all else all.filter { it.level == level }).filter { plain(query) in plain(it.title + " " + it.by) }
    Page(bar = { Bar(app, Tab.SONGS) }) {
        Title("Músicas")
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.fundo).heightIn(min = 52.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(Ic.SEARCH, C.rosa, size = 22.dp)
            BasicTextField(query, { query = it }, Modifier.weight(1f).semantics { contentDescription = "Buscar música ou compositor" }, textStyle = T.body.copy(color = C.marfim), singleLine = true, cursorBrush = SolidColor(C.latao),
                decorationBox = { inner -> Box { if (query.isEmpty()) Txt("Buscar música ou compositor", color = C.rosa); inner() } })
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            for (l in listOf<Level?>(null) + Level.entries) {
                val on = l == level
                Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).background(if (on) C.marfim else C.fundo).selectable(on, role = Role.Tab) { level = l }.padding(horizontal = 14.dp), Alignment.Center) { Txt(l?.label ?: "Todas", T.strong, if (on) C.laca else C.marfim) }
            }
        }
        if (query.isEmpty() && level == null) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.marfim).clickable(role = Role.Button) { app.go(Screen.Expedition) }.padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Landscape("noite", Modifier.size(92.dp, 68.dp))
                Column { Txt("Expedition 33", T.small, C.laca); Txt("Trilha sonora, Lorien Testard", T.note, C.ebano) }
            }
            SideButton("Adicionar uma música sua", icon = Ic.ADD) { app.go(Screen.Add(null)) }
        }
        if (found.isEmpty()) Card { Txt("Nada com “$query”", T.strong); Txt("Você pode adicionar a música com um arquivo MIDI ou uma gravação.", color = C.rosa) }
        for ((group, items) in found.groupBy { it.level?.label ?: "Suas músicas" }) {
            if (level == null) Title(group, T.strong, Modifier.padding(top = 4.dp), C.latao)
            for (s in items) SongRow(app, s.id, s.title, s.by) { app.go(Screen.Song(s.id)) }
        }
        if (level != null) Txt("Cada música tem versão simplificada e completa.", T.note, C.rosa)
    }
}

@Composable
private fun SongRow(app: AppState, id: String, title: String, by: String, open: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.painel).clickable(role = Role.Button, onClick = open).padding(8.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Cover(app.store, id, Modifier.size(60.dp, 46.dp), 8.dp)
    Column(Modifier.weight(1f)) { Txt(title, T.strong); Txt(by, T.note, C.rosa) }
}

@Composable
fun ProgressTab(app: AppState) {
    val week = app.store.week()
    val p = app.store.progress
    val naming = app.store.settings.naming
    val level = app.store.settings.level
    val next = app.store.nextLesson(level)
    Page(bar = { Bar(app, Tab.PROGRESS) }) {
        Title("Seu progresso")
        val total = week.sum()
        Txt(if (total == 1) "1 minuto nesta semana" else "$total minutos nesta semana", T.small, C.latao)
        val text = rememberTextMeasurer()
        Canvas(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = "Minutos por dia: " + listOf("segunda", "terça", "quarta", "quinta", "sexta", "sábado", "domingo").zip(week).joinToString { "${it.first} ${it.second}" } }) {
            val names = listOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom")
            val slot = size.width / 7
            val base = size.height - 26.dp.toPx()
            val most = maxOf(10, week.max())
            for (i in 0..6) {
                val h = maxOf(3.dp.toPx(), base * week[i] / most)
                drawRoundRect(if (week[i] > 0) C.latao else C.painel, Offset(i * slot + slot * 0.15f, base - h), Size(slot * 0.7f, h), CornerRadius(6.dp.toPx()))
                val n = text.measure(names[i], T.note.copy(color = C.rosa))
                drawText(n, topLeft = Offset(i * slot + (slot - n.size.width) / 2, base + 4.dp.toPx()))
                if (week[i] > 0) {
                    val v = text.measure("${week[i]}", T.note.copy(color = if (h > 26.dp.toPx()) C.ebano else C.marfim))
                    drawText(v, topLeft = Offset(i * slot + (slot - v.size.width) / 2, if (h > 26.dp.toPx()) base - h + 4.dp.toPx() else base - h - v.size.height))
                }
            }
        }
        val lessons = p.lessons.size
        val nextName = LESSONS.firstOrNull { it.id == next }?.title ?: PIECE_LESSONS.firstOrNull { it.first == next }?.second
        Card { Txt(if (lessons == 1) "1 lição concluída" else "$lessons lições concluídas", T.strong); Txt(nextName?.let { "A próxima é $it." } ?: "Você terminou este nível.", color = C.rosa) }
        val songs = p.songs.keys
        Card {
            Txt(if (songs.size == 1) "1 música inteira" else "${songs.size} músicas inteiras", T.strong)
            Txt(if (songs.isEmpty()) "Toque uma até o fim para ela aparecer aqui." else songs.toList().takeLast(3).joinToString("\n") { k -> "${app.title(k.substringBefore('/')).ifEmpty { "Música removida" }}, versão ${if (k.endsWith("simples")) "simplificada" else "completa"}: ${p.songs[k]}%" }, color = C.rosa)
        }
        val swaps = p.confusions.entries.sortedByDescending { it.value }.take(3).map { it.key }
        Card {
            Txt("Notas que você mais troca", T.strong)
            Txt(if (swaps.isEmpty()) "Nenhuma por enquanto." else joinNames(swaps.map { "${noteName(it.expected, naming)} por ${noteName(it.played, naming)}" }) + ".", color = C.rosa)
        }
        if (swaps.isNotEmpty()) MainButton("Treinar as notas trocadas") { app.go(Screen.Play(Plan("Notas trocadas", confusionDrill(swaps), Mode.WAIT, Origin.Drill, view = View.STEPS))) }
    }
}

@Composable
private fun Setting(name: String, value: String, open: () -> Unit) = Card(onClick = open) { Txt(name, T.strong); Txt(value, color = C.rosa) }

@Composable
fun SettingsTab(app: AppState) {
    val s = app.store.settings
    val context = LocalContext.current
    fun pickTime() = TimePickerDialog(context, { _, h, m -> app.store.update { copy(reminder = h * 60 + m) }; Reminder.set(context, h * 60 + m) }, (s.reminder ?: 1140) / 60, (s.reminder ?: 1140) % 60, true).show()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) pickTime() }
    Page(bar = { Bar(app, Tab.SETTINGS) }) {
        Title("Ajustes")
        Setting("Nível", LEVEL_TEXT.first { it.first == s.level }.second) { app.go(Screen.PickLevel) }
        Setting("Instrumento", s.instrument.label) { app.go(Screen.PickPiano) }
        Setting("Microfone", if (app.mic.allowed) "Liberado. Testar o som" else "Desligado. Toque para liberar") { app.go(if (app.mic.allowed) Screen.SoundTest else Screen.MicIntro) }
        Setting("Prática", "${s.view.label}, velocidade ${s.speed}%") { app.go(Screen.PracticeSettings) }
        Title("Nome das notas", T.strong, Modifier.padding(top = 4.dp), C.latao)
        Segments(listOf(Naming.DO_RE_MI to "Dó, Ré, Mi", Naming.C_D_E to "C, D, E"), s.naming) { v -> app.store.update { copy(naming = v) } }
        Card {
            Txt("Volume do piano no app: ${s.volume}%", T.strong)
            Slider(s.volume, 0..100, "Volume", "${s.volume}%", step = 5) { v -> app.store.update { copy(volume = v) }; app.engine.volume = v / 100f }
        }
        Card {
            Txt("Sensibilidade do microfone: ${s.sensitivity}%", T.strong)
            Txt("Aumente se o app não ouvir notas suaves. Diminua se ele ouvir barulhos.", T.note, C.rosa)
            Slider(s.sensitivity, 0..100, "Sensibilidade", "${s.sensitivity}%", step = 10) { v -> app.store.update { copy(sensitivity = v) }; app.mic.detector.sensitivity = v / 100f }
        }
        Toggle("Lembrete para praticar", s.reminder?.let { "Todo dia, %d:%02d".format(it / 60, it % 60) } ?: "Desligado", s.reminder != null) { on ->
            if (!on) { app.store.update { copy(reminder = null) }; Reminder.set(context, null) }
            else if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else pickTime()
        }
        Setting("Créditos", "Partituras, sons e fontes") { app.go(Screen.Credits) }
    }
}

@Composable
fun PracticeSettingsScreen(app: AppState) {
    val s = app.store.settings
    Page(app::back, "Ajustes da prática", bottom = { MainButton("Salvar ajustes", onClick = app::back) }) {
        Title("Velocidade: ${s.speed}%", T.small)
        Slider(s.speed, 25..150, "Velocidade", "${s.speed}%", step = 5) { v -> app.store.update { copy(speed = v) } }
        Txt("De 25% a 150%. O tom da música não muda.", T.note, C.rosa)
        Title("Ver a música como", T.small)
        Segments(View.entries.map { it to it.label }, s.view) { v -> app.store.update { copy(view = v) } }
        Title("Mostrar a próxima tecla", T.small)
        for (h in Hints.entries) Pick(h.label, h == s.hints) { app.store.update { copy(hints = h) } }
        Title("Quando eu errar", T.small)
        Pick("Esperar eu acertar", !s.follow) { app.store.update { copy(follow = false) } }
        Pick("Seguir a música", s.follow) { app.store.update { copy(follow = true) } }
        Toggle("Metrônomo", "No modo No ritmo", s.metronome) { v -> app.store.update { copy(metronome = v) } }
    }
}

@Composable
private fun Pick(text: String, on: Boolean, set: () -> Unit) = Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) C.marfim else C.painel).selectable(on, role = Role.RadioButton, onClick = set).padding(16.dp, 11.dp), Alignment.CenterStart) { Txt(text, if (on) T.strong else T.body, if (on) C.laca else C.marfim) }

// Lição e resultado

@Composable
fun BeforeScreen(app: AppState, id: String) {
    val l = LESSONS.first { it.id == id }
    val naming = app.store.settings.naming
    Page(app::back, l.title, bottom = {
        if (l.score != null) {
            SideButton("Ouvir a música antes") { app.go(Screen.Play(app.planLesson(id, Mode.LISTEN))) }
            MainButton("Tocar no meu tempo") { app.go(Screen.Play(app.planLesson(id, Mode.WAIT))) }
        } else MainButton("Começar") { app.go(Screen.Find(id)) }
    }) {
        Title(l.before)
        Txt(l.how, color = C.rosa)
        val s = l.score
        if (s != null) {
            // Onde cada mão pousa: a primeira tecla de cada dedo.
            for (hand in Hand.entries) {
                val notes = s.notes.filter { it.hand == hand }
                if (notes.isEmpty()) continue
                val place = notes.take(24).filter { it.finger != null }.distinctBy { it.finger }.distinctBy { it.midi }
                if (s.hands.size == 2) Txt(if (hand == Hand.RIGHT) "Mão direita" else "Mão esquerda", T.strong, handColor(hand))
                val lo = notes.minOf { it.midi } / 12 * 12
                Keyboard(lo..lo + 12 * maxOf(1, (notes.maxOf { it.midi } - lo + 11) / 12), place.associate { it.midi to KeyMark(handColor(hand), finger = it.finger) }, naming, Modifier.fillMaxWidth().height(if (s.hands.size == 2) 150.dp else 190.dp), s.flats)
            }
            Txt("Os números são os dedos: 1 é o polegar, 5 é o mindinho.", T.note, C.rosa)
        } else Keyboard(60..72, l.steps[0].accept.associate { 60 + it to KeyMark(C.latao) }, naming.takeIf { id != "grupos" }, Modifier.fillMaxWidth().height(190.dp))
    }
}

@Composable
fun DoneScreen(app: AppState, s: Screen.Done) {
    val r = s.result
    val lesson = (s.plan.origin as? Origin.OfLesson)?.id
    val good = r.accuracy >= 0.7
    Page(app::back, s.plan.title, bottom = {
        val spot = r.hardSpot
        if (spot != null) {
            MainButton("Treinar só o trecho difícil") { app.swap(Screen.Play(s.plan.copy(title = "${s.plan.title}, trecho", full = s.plan.full.slice(spot.start, spot.endInclusive), mode = Mode.WAIT, origin = Origin.Drill))) }
            SideButton("Tocar tudo de novo") { app.swap(Screen.Play(s.plan)) }
        } else MainButton("Tocar de novo") { app.swap(Screen.Play(s.plan)) }
        SideButton(if (lesson != null) "Voltar às lições" else "Voltar") { if (lesson != null) app.home(Tab.LESSONS) else app.back() }
    }) {
        Title(if (r.firstTry == r.total) "Você tocou sem errar" else if (good) "Você tocou até o fim" else "Vale repetir mais devagar")
        Txt(if (s.plan.mode == Mode.RHYTHM) "${r.hits} de ${r.total} notas na hora certa." else "${r.firstTry} de ${r.total} notas certas de primeira.", T.strong, C.latao)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.fundo).padding(20.dp), Arrangement.spacedBy(6.dp)) {
            Title("O que eu ouvi", T.small)
            for ((t, d) in Coach.report(r, s.plan.mode, app.store.settings.naming)) { Txt(t, T.strong, C.latao, Modifier.padding(top = 4.dp)); Txt(d) }
        }
        if (lesson != null && !good) Txt("Com 70% das notas a lição fica como feita.", T.note, C.rosa)
    }
}

// Músicas

@Composable
fun SongScreen(app: AppState, id: String) {
    val store = app.store
    val song = SONGS.firstOrNull { it.id == id }
    val mine = store.mine.firstOrNull { it.id == id }
    if (song == null && mine == null) { LaunchedEffect(Unit) { app.back() }; return }
    var complete by rememberSaveable { mutableStateOf(false) }
    val score = remember(complete) { store.score(id, complete) }
    var hand by rememberSaveable { mutableStateOf<Hand?>(if (score.hands.size == 1) score.hands.first() else null) }
    var removing by remember { mutableStateOf(false) }
    val title = song?.title ?: mine!!.title
    val use = if (hand == null || hand in score.hands) hand else null
    fun play(mode: Mode) = app.go(Screen.Play(Plan(title, score, mode, Origin.OfSong(id, complete), use.takeIf { score.hands.size == 2 })))
    Page(app::back, if (mine?.slot != null) "Expedition 33" else "Músicas", bottom = {
        MainButton("Tocar no meu tempo") { play(Mode.WAIT) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SideButton("Ouvir", Modifier.weight(1f)) { play(Mode.LISTEN) }
            SideButton("No ritmo", Modifier.weight(1f)) { play(Mode.RHYTHM) }
        }
    }) {
        Cover(store, id, Modifier.fillMaxWidth().height(140.dp), 16.dp)
        Column { Title(title, T.small); Txt(song?.composer ?: if (mine?.slot != null) EXPEDITION_COMPOSER else "Adicionada por você", color = C.rosa) }
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
            for (c in listOf(false, true)) Card(Modifier.weight(1f).fillMaxHeight(), chosen = c == complete, onClick = { complete = c; val h = store.score(id, c).hands; hand = if (h.size == 1) h.first() else null }, selectable = true) {
                Txt(if (c) "Completa" else "Simplificada", T.strong, if (c == complete) C.laca else C.marfim)
                Txt(song?.let { versionText(it.level, c) } ?: if (c) "Todas as notas do arquivo." else "Só a melodia, uma nota por vez.", T.note, if (c == complete) C.ebano else C.rosa)
            }
        }
        if (score.hands.size == 2) {
            Txt("Qual mão praticar", T.strong)
            Segments(listOf(Hand.RIGHT to "Direita", Hand.LEFT to "Esquerda", null to "Duas"), use) { hand = it }
        }
        Column {
            Txt("Velocidade: ${store.settings.speed}%", T.strong)
            Slider(store.settings.speed, 25..150, "Velocidade", "${store.settings.speed}%", step = 5) { v -> store.update { copy(speed = v) } }
        }
        store.progress.songs["$id/${if (complete) "completa" else "simples"}"]?.let { Txt("Seu melhor resultado nesta versão: $it%", T.note, C.latao) }
        if (mine != null) {
            if (removing) Card {
                Txt("Remover “$title” deste celular?", T.strong)
                Gap(8.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SideButton("Remover", Modifier.weight(1f)) { app.back(); store.removeSong(id) }
                    SideButton("Manter", Modifier.weight(1f)) { removing = false }
                }
            } else Row(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { removing = true }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Ic.TRASH, C.rosa, size = 20.dp); Txt("Remover música", T.note, C.rosa) }
        }
    }
}

@Composable
fun ExpeditionScreen(app: AppState) = Page(app::back, "Músicas") {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Landscape("noite", Modifier.size(118.dp, 96.dp), 14.dp)
        Column { Title("Expedition 33", T.small); Txt("Trilha sonora de $EXPEDITION_COMPOSER, em versões para piano.", T.note, C.rosa) }
    }
    val have = app.store.mine.filter { it.slot != null }.associateBy { it.slot }
    val (ready, missing) = EXPEDITION.partition { it in have }
    if (ready.isNotEmpty()) Title("Prontas para tocar", T.strong, color = C.latao)
    for (n in ready) SongRow(app, have.getValue(n).id, n, "Simplificada e completa") { app.go(Screen.Song(have.getValue(n).id)) }
    if (missing.isNotEmpty()) Title("Falta adicionar as notas", T.strong, color = C.latao)
    for (n in missing) SongRow(app, n, n, "Toque para escolher o MIDI ou a gravação") { app.go(Screen.Add(n)) }
    SideButton("Adicionar outra faixa", icon = Ic.ADD) { app.go(Screen.Add(null)) }
}

@Composable
fun AddScreen(app: AppState, slot: String?) {
    val scope = rememberCoroutineScope()
    val midi = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> app.importMidi(scope, u, slot) } }
    val audio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> app.importAudio(scope, u, slot) } }
    LaunchedEffect(Unit) { app.importError = null }
    if (app.reading >= 0) {
        androidx.activity.compose.BackHandler { app.cancelReading() }
        Page(app::cancelReading, "Ouvindo a gravação", bottom = { SideButton("Cancelar", onClick = app::cancelReading) }) {
            Title("${(app.reading * 100).toInt()}% da música lida")
            Canvas(Modifier.fillMaxWidth().height(8.dp)) { val r = CornerRadius(size.height); drawRoundRect(C.fundo, cornerRadius = r); drawRoundRect(C.latao, size = Size(size.width * app.reading, size.height), cornerRadius = r) }
            Txt("O app está separando as notas. Depois você ouve o resultado antes de salvar.", color = C.rosa)
        }
        return
    }
    Page(app::back, "Adicionar música") {
        Title(slot ?: "Toque a música que você quiser")
        Txt("Escolha um arquivo do celular. O app monta a versão simplificada e a completa.", color = C.rosa)
        app.importError?.let { Card(color = C.feltro) { Txt(it, T.strong) } }
        Card(onClick = { midi.launch(arrayOf("audio/midi", "audio/x-midi", "audio/mid", "application/octet-stream", "*/*")) }) { Txt("Escolher arquivo MIDI", T.strong); Txt("Notas exatas. É a melhor opção.", color = C.rosa) }
        Card(onClick = { audio.launch(arrayOf("audio/*")) }) { Txt("Escolher gravação", T.strong); Txt("MP3, WAV ou FLAC. As notas saem aproximadas.", color = C.rosa) }
        Txt("Gravações de piano solo dão o melhor resultado. Voz e outros instrumentos atrapalham.", T.note, C.rosa)
        Txt("O arquivo fica só neste celular.", T.note, C.rosa)
    }
}

@Composable
fun ReviewScreen(app: AppState, s: Screen.Review) {
    var title by rememberSaveable { mutableStateOf(s.title) }
    var cover by rememberSaveable { mutableStateOf(s.slot ?: "noite") }
    var photo by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val simple = remember { simplify(s.score, null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val kept = withContext(Dispatchers.IO) { app.store.keepPhoto(uri) }
            failed = kept == null
            if (kept != null) { photo = kept; cover = kept }
        }
    }
    val image = remember(photo) { photo?.let { app.store.photo(it) } }
    @Composable fun Face(name: String, m: Modifier, corner: androidx.compose.ui.unit.Dp) = when {
        name.startsWith("foto:") && image != null -> PhotoCover(image, m, corner)
        name == "notas" -> NotesCover(simple, m, corner)
        else -> Landscape(name, m, corner)
    }
    fun listen(complete: Boolean) = app.go(Screen.Play(Plan(title, if (complete) s.score else simple, Mode.LISTEN, Origin.Drill)))
    Page(app::back, "Adicionar música", bottom = {
        MainButton("Salvar nas minhas músicas") {
            val saved = app.store.addSong(title, s.score, cover, s.slot)
            app.home(Tab.SONGS)
            if (s.slot != null) app.go(Screen.Expedition)
            app.go(Screen.Song(saved.id))
        }
    }) {
        BasicTextField(title, { title = it.take(60) }, Modifier.fillMaxWidth().semantics { contentDescription = "Nome da música" }, textStyle = T.title.copy(color = C.marfim), cursorBrush = SolidColor(C.latao))
        Txt("Toque no nome para mudar. Escolha uma imagem e confira as versões.", color = C.rosa)
        Face(cover, Modifier.fillMaxWidth().height(170.dp), 16.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (c in listOfNotNull(photo, s.slot ?: "noite", "mar".takeIf { photo == null }, "notas")) {
                val on = c == cover
                Box(Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(10.dp)).then(if (on) Modifier.border(3.dp, C.latao, RoundedCornerShape(10.dp)) else Modifier).selectable(on, role = Role.RadioButton) { cover = c }.semantics { contentDescription = "Capa ${if (c.startsWith("foto:")) "da galeria" else c}" }.padding(if (on) 3.dp else 0.dp)) { Face(c, Modifier.fillMaxSize(), 8.dp) }
            }
            Box(Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(10.dp)).background(C.fundo).clickable(role = Role.Button) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Alignment.Center) { Txt("Galeria", T.strong, lines = 1) }
        }
        if (failed) Txt("Não consegui abrir essa imagem. Escolha outra.", T.note, C.latao)
        Card(onClick = { listen(false) }) { Txt("Simplificada", T.strong); Txt("Só a melodia, uma nota por vez, com ${simple.notes.size} notas. Toque para ouvir.", color = C.rosa) }
        Card(onClick = { listen(true) }) { Txt("Completa", T.strong); Txt("Todas as ${s.score.notes.size} notas do arquivo. Toque para ouvir.", color = C.rosa) }
    }
}

@Composable
fun CreditsScreen(app: AppState) = Page(app::back, "Créditos") {
    Title("Quem ajudou")
    for ((t, d) in listOf(
        "Som do piano" to "Salamander Grand Piano V3, de Alexander Holm. Licença CC BY 3.0 (creativecommons.org/licenses/by/3.0). As gravações foram encurtadas e convertidas.",
        "Partituras" to "Edições do Mutopia Project (mutopiaproject.org), convertidas para MIDI. Em domínio público ou CC0: Prelúdio em Dó, Minueto em Sol, Para Elisa, Prelúdio em Mi menor, Clair de Lune, Gymnopédie nº 1, Marcha Turca e Canção de Ninar.",
        "Cânone em Ré" to "Edição de Michael Fischer v. Mollard, CC BY 4.0 (creativecommons.org/licenses/by/4.0). Reduzida para piano neste app.",
        "Noturno op. 9 nº 2" to "Edição de Renato Biolcati Rinaldi, CC BY-SA 4.0 (creativecommons.org/licenses/by-sa/4.0). Convertida para MIDI; a versão simplificada usa a mesma licença.",
        "Sonata ao Luar" to "Edição de Stewart Holmes, CC BY-SA 2.5 (creativecommons.org/licenses/by-sa/2.5). Convertida para MIDI; a versão simplificada usa a mesma licença.",
        "Outras músicas" to "Ode à Alegria, Sinfonia Surpresa, Largo, Brilha Estrelinha e A Primavera são arranjos feitos para este app, a partir de temas em domínio público.",
        "Letras e símbolos" to "Yeseva One, Albert Sans e Bravura, licença SIL OFL 1.1. Ícones Lucide, licença ISC.",
    )) Card { Txt(t, T.strong); Txt(d, color = C.rosa) }
}
