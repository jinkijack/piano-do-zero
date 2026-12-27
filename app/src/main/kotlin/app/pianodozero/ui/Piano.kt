package app.pianodozero.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pianodozero.core.HIGHEST
import app.pianodozero.core.LOWEST
import app.pianodozero.core.MIDDLE_C
import app.pianodozero.core.Naming
import app.pianodozero.core.isBlack
import app.pianodozero.core.noteName
import app.pianodozero.core.pitchClass
import app.pianodozero.core.whiteIndex

val FULL = LOWEST..HIGHEST

/** Onde fica cada tecla num teclado de [range], em pixels. */
class Keys(val range: IntRange, val width: Float) {
    private val first = whiteIndex(range.first)
    val whites = whiteIndex(range.last) - first + 1
    val unit = width / whites
    private val blackShift = floatArrayOf(0f, -0.1f, 0f, 0.1f, 0f, 0f, -0.12f, 0f, 0f, 0f, 0.12f, 0f)

    fun center(midi: Int): Float {
        val i = whiteIndex(midi) - first
        return if (isBlack(midi)) (i + 1 + blackShift[pitchClass(midi)]) * unit else (i + 0.5f) * unit
    }
    fun keyWidth(midi: Int) = if (isBlack(midi)) unit * 0.6f else unit
    fun left(midi: Int) = center(midi) - keyWidth(midi) / 2

    fun at(x: Float, y: Float, height: Float): Int? {
        if (y < height * BLACK_HEIGHT) range.firstOrNull { isBlack(it) && x >= left(it) && x < left(it) + keyWidth(it) }?.let { return it }
        return range.firstOrNull { !isBlack(it) && x >= left(it) && x < left(it) + unit }
    }
    companion object { const val BLACK_HEIGHT = 0.58f }
}

/** Como uma tecla aparece. */
class KeyMark(val color: Color, val sign: String? = null, val finger: Int? = null)

private val INK = listOf(C.latao, C.rosa)

fun DrawScope.drawKeyboard(keys: Keys, top: Float, height: Float, marks: Map<Int, KeyMark>, text: TextMeasurer?, naming: Naming?, flats: Boolean = false) {
    val gap = maxOf(1f, 1.dp.toPx() * minOf(1f, keys.unit / 40f) * 1.5f)
    val round = CornerRadius(minOf(6.dp.toPx(), keys.unit * 0.12f))
    drawRect(C.ebano, Offset(0f, top), Size(keys.width, height))
    for (pass in 0..1) for (m in keys.range) {
        val black = isBlack(m)
        if (black != (pass == 1)) continue
        val mark = marks[m]
        val x = keys.left(m)
        val w = keys.keyWidth(m)
        val h = if (black) height * Keys.BLACK_HEIGHT else height - gap
        val color = mark?.color ?: if (black) C.ebano else C.marfim
        // O arredondado de cima fica escondido atrás do feltro.
        drawRoundRect(color, Offset(x + if (black) 0f else gap / 2, top - round.y), Size(w - if (black) 0f else gap, h + round.y), round)
        if (black) drawRoundRect(C.ebano, Offset(x, top - round.y), Size(w, h + round.y), round, Stroke(gap))
        if (text == null || (black && mark == null)) continue
        val ink = if (mark == null) C.ebano else if (mark.color in INK) C.ebano else C.marfim
        val name = naming?.let { noteName(m, it, flats) }
        var y = top + h - 8.dp.toPx()
        if (name != null && (!black || mark != null)) {
            val l = text.measure(name, T.strong.copy(color = ink, fontSize = if (black) 12.sp else 16.sp, lineHeight = 18.sp))
            if (l.size.width <= w) { y -= l.size.height; drawText(l, topLeft = Offset(x + (w - l.size.width) / 2, y)) }
        }
        val big = mark?.sign ?: mark?.finger?.toString() ?: continue
        val size = minOf(if (black) 20f else 26f, w / density * (if (black) 0.9f else 1.05f)) // teclas estreitas pedem número menor
        val l = text.measure(big, T.strong.copy(color = ink, fontSize = size.sp, lineHeight = (size * 1.15f).sp))
        if (l.size.width <= w) drawText(l, topLeft = Offset(x + (w - l.size.width) / 2, y - l.size.height))
    }
}

/** O piano de 88 teclas em miniatura, com moldura na parte ampliada. */
@Composable
fun MiniPiano(marks: Map<Int, KeyMark>, zoom: IntRange?, naming: Naming, modifier: Modifier = Modifier) {
    val text = rememberTextMeasurer()
    Canvas(modifier) {
        val keys = Keys(FULL, size.width)
        val h = size.height - 28.dp.toPx()
        val t = 4.dp.toPx()
        drawKeyboard(keys, t, h, marks, null, null)
        if (zoom != null) {
            val x = keys.left(zoom.first)
            val e = keys.left(zoom.last) + keys.unit
            drawRoundRect(C.latao, Offset(x - 1.dp.toPx(), 1.dp.toPx()), Size(e - x + 2.dp.toPx(), h + 6.dp.toPx()), CornerRadius(5.dp.toPx()), Stroke(2.dp.toPx()))
        }
        val y = t + h + 3.dp.toPx()
        drawText(text.measure("Seu piano inteiro", T.note.copy(color = C.rosa)), topLeft = Offset(0f, y))
        val c = text.measure("${noteName(MIDDLE_C, naming)} central", T.note.copy(color = C.latao))
        drawCircle(C.feltro, minOf(3.dp.toPx(), keys.unit * 0.3f), Offset(keys.center(MIDDLE_C), t + h - keys.unit * 0.5f))
        drawText(c, topLeft = Offset(keys.center(MIDDLE_C) - c.size.width / 2, y))
    }
}

/** Teclado grande que responde ao toque. */
@Composable
fun Keyboard(range: IntRange, marks: Map<Int, KeyMark>, naming: Naming?, modifier: Modifier = Modifier, flats: Boolean = false, down: ((Int) -> Unit)? = null, up: (Int) -> Unit = {}) {
    val text = rememberTextMeasurer()
    val press by rememberUpdatedState(down)
    val release by rememberUpdatedState(up)
    val lit = marks.keys.sorted().joinToString { noteName(it, naming ?: Naming.DO_RE_MI, flats) }
    var m = modifier.semantics { contentDescription = if (lit.isEmpty()) "Teclado" else "Teclado. Aceso: $lit" }
    if (down != null) m = m.then(remember(range) { Modifier.touchAll(range, { press?.invoke(it) }, { release(it) }) })
    Canvas(m) {
        val felt = 7.dp.toPx()
        drawKeyboard(Keys(range, size.width), felt, size.height - felt, marks, text, naming, flats)
        drawRect(C.feltro, size = Size(size.width, felt))
    }
}

/** Entrega cada dedo que desce, sobe ou desliza para outra tecla. */
private fun Modifier.touchAll(range: IntRange, down: (Int) -> Unit, up: (Int) -> Unit) = pointerInput(range) {
    val fingers = HashMap<PointerId, Int>()
    awaitEachGesture {
        fun hit(p: Offset) = Keys(range, size.width.toFloat()).at(p.x, p.y, size.height.toFloat())
        val first = awaitFirstDown(requireUnconsumed = false)
        hit(first.position)?.let { fingers[first.id] = it; down(it) }
        first.consume()
        do {
            val e = awaitPointerEvent()
            for (c in e.changes) {
                if (c.changedToDown()) hit(c.position)?.let { fingers[c.id] = it; down(it) }
                else if (c.pressed && c.id in fingers) {
                    val n = hit(c.position)
                    if (n != null && n != fingers[c.id]) { fingers[c.id]?.let(up); fingers[c.id] = n; down(n) }
                } else if (!c.pressed) fingers.remove(c.id)?.let(up)
                c.consume()
            }
        } while (e.changes.any { it.pressed })
        fingers.values.forEach(up)
        fingers.clear()
    }
}

internal fun small(style: TextStyle, sp: Int) = style.copy(fontSize = sp.sp, lineHeight = (sp + 3).sp)
