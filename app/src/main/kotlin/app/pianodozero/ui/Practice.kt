package app.pianodozero.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.pianodozero.AppState
import app.pianodozero.Plan
import app.pianodozero.Screen
import app.pianodozero.Session
import app.pianodozero.Source
import app.pianodozero.Tab
import app.pianodozero.View
import app.pianodozero.core.FindStep
import app.pianodozero.core.LESSONS
import app.pianodozero.core.MIDDLE_C
import app.pianodozero.core.Mode
import app.pianodozero.core.Naming
import app.pianodozero.core.Tone
import app.pianodozero.core.noteName
import app.pianodozero.core.pitchClass
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private val sides @Composable get() = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)

/** Tamanho da miniatura do piano: acompanha a altura da tela. */
private val SMALL_KEYS = 74.dp

@Composable
fun PracticeScreen(app: AppState, plan: Plan) {
    val again = remember { app.live?.plan === plan }
    val session = remember { app.live?.takeIf { again } ?: Session(plan, app.engine, { app.store.settings }, false).also { app.live = it } }
    val settings = app.store.settings
    var panel by remember { mutableStateOf(false) }
    var startedMic by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startedMic = app.listen(true)
        session.micOn = startedMic
        if (startedMic && plan.hand != null) session.restart() // sem o acompanhamento, que confundiria o microfone
    }
    val quiet = plan.mode == Mode.LISTEN

    DisposableEffect(Unit) {
        startedMic = !quiet && app.listen(true)
        session.micOn = startedMic
        app.listener = { midi, down, at, source, level -> if (down) session.press(midi, at, source, level) else session.release(midi) }
        app.onNoise = { session.noise() }
        if (!again) session.start()
        onDispose { app.listener = null; app.onNoise = null; app.engine.pause(); app.listen(false) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { session.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { if (!quiet && app.mic.allowed) { startedMic = app.listen(true); session.micOn = startedMic } }
    LaunchedEffect(Unit) {
        while (!session.finished) withFrameNanos { session.frame(System.nanoTime()) }
        app.finish(session)
    }
    SideEffect { app.mic.detector.expected = session.expected() }
    LaunchedEffect(session.version) { app.mic.detector.expected = session.expected() }
    LaunchedEffect(Unit) { while (true) { withFrameNanos { }; if (plan.mode == Mode.RHYTHM) app.mic.detector.expected = session.expected() } }
    BackHandler { if (panel) { panel = false; session.resume() } else if (session.paused || quiet) app.leave(session) else session.pause() }

    val view = plan.view ?: settings.view
    val open = { session.pause(); panel = true }
    Box(Modifier.fillMaxSize().background(C.laca)) {
        if (view == View.CASCADE) Column(Modifier.fillMaxSize().windowInsetsPadding(sides)) {
            CascadeBar(session, { app.leave(session) }, open)
            CascadeView(session, settings.ahead, Modifier.weight(1f).fillMaxWidth(), app::touch, app::lift)
        } else Column(Modifier.fillMaxSize().windowInsetsPadding(sides)) {
            val range = remember { session.score.keyRange() }
            TopRow(plan.title, (session.beat / session.score.length).toFloat(), { app.leave(session) }, if (quiet) null else open)
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(16.dp)) {
                Words(session.say.title, session.say.detail, session.say.tone, Modifier.weight(1f))
                if (quiet) Column(horizontalAlignment = Alignment.End) {
                    Small("Agora eu toco") { app.engine.pause(); app.swap(Screen.Play(plan.copy(mode = Mode.WAIT))) }
                } else Ear(app, session.heard.ifEmpty { "Ouvindo…" }, session.say.tone, startedMic || app.usb.name != null) { ask.launch(android.Manifest.permission.RECORD_AUDIO) }
            }
            MiniPiano(keyMarks(session).mapValues { KeyMark(it.value.color) }, if (view == View.STEPS) range else null, settings.naming, Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 6.dp).height(SMALL_KEYS))
            Gap(4.dp)
            if (view == View.STEPS) StepsView(session, range, settings.naming, Modifier.weight(1f).fillMaxWidth(), app::touch, app::lift)
            else ScoreView(session, settings.naming, !plan.nameless, Modifier.weight(1f).fillMaxWidth())
        }
        if (session.paused && !panel) PausePanel(session, cascade = view == View.CASCADE) { app.leave(session) }
        if (panel) TimePanel(app, session, view, { panel = false; session.resume() }, { app.go(Screen.PracticeSettings) })
    }
}

@Composable
private fun TopRow(title: String, progress: Float, back: () -> Unit, settings: (() -> Unit)?, action: Pair<String, () -> Unit>? = null) =
    Row(Modifier.fillMaxWidth().height(50.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        IconButton(Ic.BACK, "Voltar", onClick = back)
        Row(Modifier.weight(1f), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Txt(title, T.strong, lines = 1, modifier = Modifier.weight(1f, fill = false))
        if (progress >= 0) Canvas(Modifier.width(200.dp).height(6.dp)) {
            val r = CornerRadius(size.height)
            drawRoundRect(C.fundo, cornerRadius = r)
            drawRoundRect(C.latao, size = Size(size.width * progress.coerceIn(0f, 1f), size.height), cornerRadius = r)
        }
        }
        action?.let { Small(it.first, quiet = !it.first.startsWith("Ir"), onClick = it.second) }
        if (settings != null) IconButton(Ic.SLIDERS, "Pausar e ajustar", onClick = settings)
    }

@Composable
private fun Words(title: String, detail: String, tone: Tone, modifier: Modifier = Modifier) = Column(modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
    Txt(title, T.small, if (tone == Tone.RIGHT) C.latao else C.marfim, lines = 1)
    Txt(detail, T.body, C.rosa, lines = 2)
}

/** A corda que vibra com o som e o que o app entendeu. */
@Composable
private fun Ear(app: AppState, heard: String, tone: Tone, on: Boolean, enable: () -> Unit) = Column(Modifier.width(230.dp), horizontalAlignment = Alignment.End) {
    if (!on) { Small("Ligar microfone", onClick = enable); return@Column }
    var phase by remember { mutableStateOf(0f) }
    var level by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { phase = (it / 1e9 * 9 % (2 * PI)).toFloat(); level += (app.mic.detector.level - level) * 0.25f } }
    Canvas(Modifier.fillMaxWidth().height(30.dp).semantics { contentDescription = "Volume do microfone" }) {
        val p = Path()
        for (i in 0..60) {
            val u = i / 60f
            val y = size.height / 2 + sin(u * 40 + phase) * sin(u * PI).toFloat() * level * size.height * 0.48f
            if (i == 0) p.moveTo(0f, y) else p.lineTo(u * size.width, y)
        }
        drawPath(p, when (tone) { Tone.RIGHT -> C.acerto; Tone.WRONG, Tone.NOISE -> C.feltro; else -> C.rosa }, style = Stroke(2.5.dp.toPx()))
    }
    Txt(heard, T.strong, C.rosa, lines = 1)
}

@Composable
private fun Small(text: String, quiet: Boolean = false, onClick: () -> Unit) =
    Box(Modifier.height(48.dp).clip(RoundedCornerShape(10.dp)).background(if (quiet) C.laca else C.latao).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp), Alignment.Center) { Txt(text, T.strong, if (quiet) C.marfim else C.ebano) }

private fun clock(seconds: Double) = "%d:%02d".format((seconds / 60).toInt(), (seconds % 60).toInt())

@Composable
private fun CascadeBar(s: Session, back: () -> Unit, tempo: () -> Unit) = Row(Modifier.fillMaxWidth().height(50.dp).padding(horizontal = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    IconButton(Ic.BACK, "Voltar", onClick = back)
    Txt(s.plan.title, T.strong, lines = 1, modifier = Modifier.width(170.dp))
    Canvas(
        Modifier.weight(1f).height(48.dp).semantics { contentDescription = "Linha do tempo" }
            .pointerInput(Unit) { detectTapGestures { s.goTo(s.score.length * (it.x / size.width)) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> s.goTo(s.score.length * (c.position.x / size.width)); c.consume() } },
    ) {
        val h = 6.dp.toPx()
        val y = size.height / 2 - h / 2
        val x = (size.width * (s.beat / s.score.length).toFloat()).coerceIn(0f, size.width)
        drawRoundRect(C.fundo, Offset(0f, y), Size(size.width, h), CornerRadius(h))
        s.loop?.let {
            val a = size.width * (it.start / s.score.length).toFloat()
            val b = size.width * (it.endInclusive / s.score.length).toFloat()
            drawRoundRect(C.rosaEscuro, Offset(a, y), Size(b - a, h), CornerRadius(h))
        }
        drawRoundRect(C.latao, Offset(0f, y), Size(x, h), CornerRadius(h))
        drawCircle(C.latao, 8.dp.toPx(), Offset(x, size.height / 2))
    }
    Txt("${clock((s.beat / s.score.bpm * 60).coerceAtLeast(0.0))} de ${clock(s.duration)}", T.note, C.rosa)
    IconButton(if (s.paused) Ic.PLAY else Ic.PAUSE, if (s.paused) "Tocar" else "Pausar") { if (s.paused) s.resume() else s.pause() }
    Box(Modifier.height(40.dp).clip(RoundedCornerShape(10.dp)).background(C.marfim).clickable(role = Role.Button, onClick = tempo).padding(horizontal = 14.dp), Alignment.Center) { Txt("Tempo ${s.speed}%", T.strong, C.laca) }
}

@Composable
private fun PausePanel(s: Session, cascade: Boolean, leave: () -> Unit) {
    // Na cascata a música continua visível, para escolher o ponto na linha do tempo.
    Box(Modifier.fillMaxSize().then(if (cascade) Modifier.padding(top = 50.dp) else Modifier.background(C.fundo).pointerInput(Unit) { detectTapGestures { } }), if (cascade) Alignment.TopCenter else Alignment.Center) {
        Column(Modifier.padding(top = if (cascade) 16.dp else 0.dp).width(if (cascade) 480.dp else 300.dp).clip(RoundedCornerShape(14.dp)).background(if (cascade) C.laca else C.fundo).padding(if (cascade) 16.dp else 0.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            Txt(if (cascade) "Em pausa" else "Música em pausa", T.small)
            if (cascade) {
                Txt("Arraste a linha do tempo para ir a outro ponto.", T.body, C.rosa)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MainButton("Continuar", Modifier.weight(1f)) { s.resume() }
                    SideButton("Do começo", Modifier.weight(1f)) { s.restart() }
                }
            } else {
                MainButton("Continuar") { s.resume() }
                SideButton("Começar de novo") { s.restart() }
                SideButton("Sair da música", onClick = leave)
            }
        }
    }
}

@Composable
private fun TimePanel(app: AppState, s: Session, view: View, close: () -> Unit, more: () -> Unit) {
    val set = app.store.settings
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxHeight().pointerInput(Unit) { detectTapGestures { close() } })
        Column(Modifier.width(430.dp).fillMaxHeight().background(C.laca).pointerInput(Unit) { detectTapGestures { } }.windowInsetsPadding(sides)) {
            Row(Modifier.fillMaxWidth().padding(24.dp, 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Title("Tempo", T.small)
                Small("Pronto", onClick = close)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
                Knob("Velocidade", "${s.speed}%, ${s.bpm.roundToInt()} batidas por minuto", s.speed, 25..150, 5) { v -> s.changeSpeed(v); app.store.update { copy(speed = v) } }
                if (view == View.CASCADE) Knob("Quanto ver antes", "${set.ahead} segundos de música", set.ahead, 2..8) { v -> app.store.update { copy(ahead = v) } }
                if (s.plan.mode != Mode.WAIT) Knob("Ajuste do som", if (set.offset == 0) "0 ms, som e imagem juntos" else "${set.offset} ms", set.offset, -300..300, 10) { v -> app.store.update { copy(offset = v) } }
                LoopRow(s)
                Toggle("Acelerar quando eu acertar", "5% a cada repetição sem erros", set.faster) { v -> app.store.update { copy(faster = v) } }
                if (s.plan.mode == Mode.RHYTHM) {
                    Toggle("Metrônomo", null, set.metronome) { v -> app.store.update { copy(metronome = v) }; s.refresh() }
                    Toggle("Contagem antes de começar", null, set.countIn) { v -> app.store.update { copy(countIn = v) } }
                }
                SideButton("Mais ajustes da prática", onClick = more)
                SideButton("Começar de novo") { s.restart(); close() }
            }
        }
    }
}

@Composable
private fun Knob(name: String, value: String, v: Int, range: IntRange, step: Int = 1, set: (Int) -> Unit) = Column {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Txt(name, T.strong); Txt(value, T.note, C.rosa) }
    Slider(v, range, name, value, step = step, onChange = set)
}

/** Repetir de um compasso a outro. */
@Composable
private fun LoopRow(s: Session) {
    val score = s.score
    val bars = score.bars
    val l = s.loop
    fun range(a: Int, b: Int) = maxOf(0.0, if (a == 1) 0.0 else score.barStart(a))..minOf(score.length, score.barStart(b + 1))
    Toggle("Repetir um trecho", if (l == null) "Escolha os compassos" else null, l != null) { on ->
        val here = score.barAt(maxOf(0.0, s.beat)).coerceIn(1, bars)
        s.changeLoop(if (on) range(here, minOf(bars, here + 3)) else null)
    }
    if (l != null) {
        val a = score.barAt(l.start + 1e-3).coerceIn(1, bars)
        val b = score.barAt(l.endInclusive - 1e-3).coerceIn(a, bars)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            Stepper("Do compasso", a, 1..b, Modifier.weight(1f)) { s.changeLoop(range(it, b)) }
            Stepper("Até o", b, a..bars, Modifier.weight(1f)) { s.changeLoop(range(a, it)) }
        }
    }
}

@Composable
private fun Stepper(label: String, v: Int, range: IntRange, modifier: Modifier, set: (Int) -> Unit) = Column(modifier.clip(RoundedCornerShape(12.dp)).background(C.painel).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Txt(label, T.note, C.rosa)
    Row(verticalAlignment = Alignment.CenterVertically) {
        for ((sign, d) in listOf("−" to -1, "" to 0, "+" to 1)) {
            if (d == 0) Txt("$v", T.strong, modifier = Modifier.width(44.dp), align = androidx.compose.ui.text.style.TextAlign.Center)
            else Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(C.fundo).clickable(v + d in range, role = Role.Button) { set(v + d) }.semantics { contentDescription = "$label ${v + d}" }, Alignment.Center) { Txt(sign, T.strong, if (v + d in range) C.marfim else C.painel) }
        }
    }
}

/** Prática sem música: achar teclas pelo desenho das pretas. */
@Composable
fun FindScreen(app: AppState, id: String) {
    val lesson = LESSONS.first { it.id == id }
    val steps = lesson.steps
    var at by remember { mutableStateOf(0) }
    var right by remember { mutableStateOf<Int?>(null) }
    var wrong by remember { mutableStateOf<Int?>(null) }
    var before by remember { mutableStateOf<Int?>(null) }
    var misses by remember { mutableStateOf(0) }
    val began = remember { System.currentTimeMillis() }
    val step: FindStep = steps[minOf(at, steps.size - 1)]
    val naming = app.store.settings.naming

    fun press(m: Int) {
        if (right != null || at >= steps.size) return
        if (pitchClass(m) in step.accept && (!step.other || m != before)) { right = m; wrong = null } else { wrong = m; misses++ }
    }
    val range = 48..72
    val good = range.filter { pitchClass(it) in step.accept && (!step.other || it != before) }
    // Qualquer região do piano serve, então aqui o microfone escuta sem esperar uma tecla específica.
    LaunchedEffect(right) {
        if (right == null) return@LaunchedEffect
        kotlinx.coroutines.delay(900)
        before = right
        misses = 0
        if (at + 1 >= steps.size) {
            app.store.lessonDone(id)
            app.store.addTime(((System.currentTimeMillis() - began) / 1000).toInt())
            app.home(Tab.LESSONS)
        } else { at++; right = null }
    }
    val hint = step.show || misses >= 2
    val marks = buildMap {
        if (hint && right == null) good.forEach { put(it, KeyMark(C.latao)) }
        wrong?.let { put(it, KeyMark(C.feltro, "✕")) }
        right?.let { put(it, KeyMark(C.acerto, "✓")) }
    }
    val title = if (right != null) "Isso mesmo" else step.ask
    val detail = when {
        right != null -> "Era essa."
        wrong != null -> (if (step.other && pitchClass(wrong!!) in step.accept) "Essa você já tocou. " else "Você tocou ${noteName(wrong!!, naming)}. ") + step.tip
        else -> step.tip.takeIf { hint } ?: lesson.how
    }
    Listening(app, lesson.title, at.toFloat() / steps.size, title, detail, if (right != null) Tone.RIGHT else if (wrong != null) Tone.WRONG else Tone.ASK, (right ?: wrong)?.let { "Ouvi: ${noteName(it, naming)}" }, marks, naming.takeIf { id != "grupos" }, ::press)
}

/** Primeira vez com o piano: confere se o app ouve o Dó central. */
@Composable
fun SoundTest(app: AppState) {
    var heard by remember { mutableStateOf<Int?>(null) }
    val ok = heard == MIDDLE_C
    LaunchedEffect(Unit) { app.mic.detector.expected = setOf(MIDDLE_C) }
    val naming = app.store.settings.naming
    val c = noteName(MIDDLE_C, naming)
    val h = heard
    val settled = app.store.settings.ready
    Listening(
        app, "Teste de som", -1f,
        if (ok) "Ouvi o seu $c" else if (h != null) "Quase: ouvi ${noteName(h, naming)}" else "Toque este $c no seu piano",
        if (ok) "O som está claro. Dá para praticar." else if (h != null && pitchClass(h) == 0) "É um $c de outra região. Procure o do meio do piano." else "É a branca à esquerda de duas pretas, no meio do piano.",
        if (ok) Tone.RIGHT else if (h != null) Tone.WRONG else Tone.ASK, h?.let { "Ouvi: ${noteName(it, naming)}" },
        buildMap { put(MIDDLE_C, KeyMark(C.latao, finger = 1)); h?.let { put(it, if (ok) KeyMark(C.acerto, "✓") else KeyMark(C.feltro, "✕")) } },
        naming, { if (!ok) heard = it },
        (if (settled) "Pronto" else if (ok) "Ir para as lições" else "Pular teste") to {
            if (settled) app.back() else { app.store.update { copy(ready = true) }; app.home(Tab.LESSONS) }
        },
    )
}

@Composable
private fun Listening(app: AppState, label: String, progress: Float, title: String, detail: String, tone: Tone, heard: String?, marks: Map<Int, KeyMark>, naming: Naming?, press: (Int) -> Unit, action: Pair<String, () -> Unit>? = null) {
    var micOn by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) micOn = app.listen(true) }
    val now = androidx.compose.runtime.rememberUpdatedState(press)
    var noisy by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        micOn = app.listen(true)
        app.listener = { midi, down, _, source, _ -> if (down) { noisy = false; if (source == Source.USB || midi in 21..108) now.value(midi) } }
        app.onNoise = { noisy = true }
        onDispose { app.listener = null; app.onNoise = null; app.listen(false); app.mic.detector.expected = emptySet() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { if (app.mic.allowed) micOn = app.listen(true) }
    val n = naming ?: app.store.settings.naming
    Column(Modifier.fillMaxSize().background(C.laca).windowInsetsPadding(sides)) {
        TopRow(label, progress, app::back, null, action)
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(16.dp)) {
            if (noisy) Words("Não consegui ouvir a nota", "Aproxime o celular do piano e toque uma tecla de cada vez.", Tone.NOISE, Modifier.weight(1f))
            else Words(title, detail, tone, Modifier.weight(1f))
            Ear(app, if (noisy) "Som misturado" else heard ?: "Ouvindo…", tone, micOn || app.usb.name != null) { ask.launch(android.Manifest.permission.RECORD_AUDIO) }
        }
        MiniPiano(marks.mapValues { KeyMark(it.value.color) }, 48..72, n, Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 6.dp).height(SMALL_KEYS))
        Box(Modifier.weight(0.38f).fillMaxWidth().padding(top = 4.dp).background(C.fundo))
        Keyboard(48..72, marks, naming, Modifier.weight(0.62f).fillMaxWidth(), down = app::touch, up = app::lift)
    }
}
