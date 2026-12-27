package app.pianodozero.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pianodozero.R
import kotlin.math.roundToInt

/** Cores aprovadas no Figma: laca de piano, feltro, latão e marfim. */
object C {
    val laca = Color(0xFF4B1022)
    val fundo = Color(0xFF2F0814)
    val painel = Color(0xFF6D1C35)
    val feltro = Color(0xFFD3203C)
    val latao = Color(0xFFFFC84A)
    val lataoEscuro = Color(0xFFD98F12)
    val rosa = Color(0xFFF2BCC6)
    val rosaEscuro = Color(0xFFCC7891)
    val marfim = Color(0xFFFFFDFA)
    val ebano = Color(0xFF1D0A11)
    val acerto = Color(0xFF2E9E66)
}

private val yeseva = FontFamily(Font(R.font.yeseva))
private val albert = FontFamily(Font(R.font.albert), Font(R.font.albert_bold, FontWeight.Bold))

object T {
    val title = TextStyle(fontFamily = yeseva, fontSize = 40.sp, lineHeight = 44.sp)
    val small = TextStyle(fontFamily = yeseva, fontSize = 28.sp, lineHeight = 32.sp)
    val body = TextStyle(fontFamily = albert, fontSize = 17.sp, lineHeight = 25.sp)
    val strong = TextStyle(fontFamily = albert, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
    val note = TextStyle(fontFamily = albert, fontSize = 15.sp, lineHeight = 21.sp)
}

@Composable
fun Txt(text: String, style: TextStyle = T.body, color: Color = C.marfim, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Unspecified, lines: Int = Int.MAX_VALUE) =
    BasicText(text, modifier, style.copy(color = color, textAlign = align), maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
fun Title(text: String, style: TextStyle = T.title, modifier: Modifier = Modifier, color: Color = C.marfim) =
    Txt(text, style, color, modifier.semantics { heading() })

/** Ícones Lucide (licença ISC), em 24 × 24. */
enum class Ic(vararg val paths: String) {
    BACK("m12 19-7-7 7-7", "M19 12H5"),
    SLIDERS("M10 5H3", "M12 19H3", "M14 3v4", "M16 17v4", "M21 12h-9", "M21 19h-5", "M21 5h-7", "M8 10v4", "M8 12H3"),
    PLAY("M5 5a2 2 0 0 1 3.008-1.728l11.997 6.998a2 2 0 0 1 .003 3.458l-12 7A2 2 0 0 1 5 19z"),
    PAUSE("M15 3h3a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1h-3a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z", "M6 3h3a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z"),
    BOOK("M12 5v16", "M20.001 19A2 2 0 0 0 22 17V5a2 2 0 0 0-1.999-2L16 3.002A5 5 0 0 0 12 5a5 5 0 0 0-4-2H4a2 2 0 0 0-2 2v12a2 2 0 0 0 1.999 2H8a5 5 0 0 1 4 2 5 5 0 0 1 4-2z"),
    MUSIC("M21 16V3a1 1 0 0 0-1.28-.96l-10 2.917a1 1 0 0 0-.72.96V19", "M15 16a3 3 0 1 0 6 0a3 3 0 1 0-6 0", "M3 19a3 3 0 1 0 6 0a3 3 0 1 0-6 0"),
    CHART("M3 3v16a2 2 0 0 0 2 2h16", "M18 17V9", "M13 17V5", "M8 17v-3"),
    SETTINGS("M14 17H5", "M19 7h-9", "M14 17a3 3 0 1 0 6 0a3 3 0 1 0-6 0", "M4 7a3 3 0 1 0 6 0a3 3 0 1 0-6 0"),
    SEARCH("m21 21-4.34-4.34", "M3 11a8 8 0 1 0 16 0a8 8 0 1 0-16 0"),
    ADD("M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z", "M14 2v5a1 1 0 0 0 1 1h5", "M9 15h6", "M12 18v-6"),
    TRASH("M10 11v6", "M14 11v6", "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6", "M3 6h18", "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2");

    val shapes: List<Path> by lazy { paths.map { PathParser().parsePathString(it).toPath() } }
}

@Composable
fun Icon(ic: Ic, color: Color = C.marfim, modifier: Modifier = Modifier, size: Dp = 26.dp) = Canvas(modifier.size(size)) {
    scale(this.size.width / 24f, Offset.Zero) {
        for (p in ic.shapes) drawPath(p, color, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Toque com área de pelo menos 48 dp e nome para o leitor de tela. */
@Composable
fun IconButton(ic: Ic, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }, Alignment.Center) { Icon(ic) }

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Box(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(if (enabled) C.latao else C.painel)
            .clickable(enabled, role = Role.Button, onClick = onClick).padding(16.dp, 12.dp),
        Alignment.Center,
    ) { Txt(text, T.strong, if (enabled) C.ebano else C.rosa, align = TextAlign.Center) }

@Composable
fun SideButton(text: String, modifier: Modifier = Modifier, icon: Ic? = null, onClick: () -> Unit) =
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).border(1.5.dp, C.rosa, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(16.dp, 12.dp),
        if (icon == null) Arrangement.Center else Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon)
        Txt(text, T.strong, align = TextAlign.Center)
    }

/** Bloco com fundo; marfim quando escolhido. */
@Composable
fun Card(modifier: Modifier = Modifier, chosen: Boolean = false, color: Color = C.painel, onClick: (() -> Unit)? = null, selectable: Boolean = false, content: @Composable ColumnScope.() -> Unit) =
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (chosen) C.marfim else color)
            .then(
                when {
                    onClick == null -> Modifier
                    selectable -> Modifier.selectable(chosen, role = Role.RadioButton, onClick = onClick)
                    else -> Modifier.clickable(role = Role.Button, onClick = onClick)
                },
            ).padding(18.dp, 14.dp),
        content = content,
    )

@Composable
fun <V> Segments(options: List<Pair<V, String>>, value: V, modifier: Modifier = Modifier, onChange: (V) -> Unit) =
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.fundo).padding(4.dp)) {
        for ((v, label) in options) {
            val on = v == value
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(9.dp)).background(if (on) C.marfim else Color.Transparent)
                    .selectable(on, role = Role.Tab) { onChange(v) }.padding(2.dp),
                Alignment.Center,
            ) { Txt(label, T.strong, if (on) C.laca else C.marfim, align = TextAlign.Center, lines = 2) }
        }
    }

@Composable
fun Slider(value: Int, range: IntRange, label: String, state: String, modifier: Modifier = Modifier, step: Int = 1, onChange: (Int) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val now by rememberUpdatedState(value)
    fun snap(f: Float) = (range.first + ((f * (range.last - range.first)) / step).roundToInt() * step).coerceIn(range)
    Canvas(
        modifier.fillMaxWidth().height(48.dp)
            .semantics {
                contentDescription = label
                stateDescription = state
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat())
                setProgress { change((it.roundToInt()).coerceIn(range)); true }
            }
            .pointerInput(range, step) {
                val pad = 14.dp.toPx()
                fun set(x: Float) { val v = snap(((x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f)); if (v != now) change(v) }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    set(down.position.x)
                    down.consume()
                    horizontalDrag(down.id) { set(it.position.x); it.consume() }
                }
            },
    ) {
        val pad = 14.dp.toPx()
        val w = size.width - 2 * pad
        val x = pad + w * (value - range.first) / (range.last - range.first)
        val h = 8.dp.toPx()
        val y = size.height / 2
        drawRoundRect(C.fundo, Offset(pad, y - h / 2), Size(w, h), CornerRadius(h))
        drawRoundRect(C.latao, Offset(pad, y - h / 2), Size(x - pad, h), CornerRadius(h))
        drawCircle(C.latao, pad, Offset(x, y))
    }
}

@Composable
fun Toggle(text: String, detail: String?, on: Boolean, color: Color = C.painel, onChange: (Boolean) -> Unit) =
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(color)
            .selectable(on, role = Role.Switch) { onChange(!on) }.padding(18.dp, 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) { Txt(text, T.strong); if (detail != null) Txt(detail, T.body, C.rosa) }
        Box(Modifier.size(52.dp, 30.dp).clip(RoundedCornerShape(15.dp)).background(if (on) C.latao else C.fundo).padding(4.dp), if (on) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(if (on) C.ebano else C.rosa))
        }
    }

/** Tela em pé: voltar, conteúdo que rola e botões fixos embaixo. */
@Composable
fun Page(back: (() -> Unit)? = null, label: String = "", bottom: (@Composable ColumnScope.() -> Unit)? = null, bar: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().background(C.laca)) {
        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(if (bar == null) SidesAll else SidesTop))) {
            if (back != null) Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 12.dp, end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(Ic.BACK, "Voltar", onClick = back)
                Txt(label, T.strong, modifier = Modifier.padding(start = 6.dp), lines = 1)
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = if (back != null) 8.dp else 24.dp, bottom = 24.dp),
                Arrangement.spacedBy(12.dp), content = content,
            )
            if (bottom != null) Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp), content = bottom)
        }
        bar?.invoke()
    }

@Composable
fun Gap(h: Dp) = Spacer(Modifier.height(h))

private val SidesAll = WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical
private val SidesTop = WindowInsetsSides.Horizontal + WindowInsetsSides.Top
