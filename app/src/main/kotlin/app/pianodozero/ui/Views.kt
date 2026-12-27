package app.pianodozero.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.pianodozero.Session
import app.pianodozero.core.Hand
import app.pianodozero.core.Mode
import app.pianodozero.core.Naming
import app.pianodozero.core.Note
import app.pianodozero.core.NoteState
import app.pianodozero.core.isBlack
import app.pianodozero.core.noteName
import app.pianodozero.core.staffStep

fun handColor(hand: Hand, black: Boolean = false) = when {
    hand == Hand.RIGHT -> if (black) C.lataoEscuro else C.latao
    else -> if (black) C.rosaEscuro else C.rosa
}

/** Teclas acesas: as pedidas, com dedo, e as que acabaram de ser tocadas. */
fun keyMarks(s: Session): Map<Int, KeyMark> {
    s.version
    val marks = HashMap<Int, KeyMark>()
    for ((m, hand) in s.lit()) {
        val finger = s.practice.chord().firstOrNull { s.practice.notes[it].midi == m }?.let { s.practice.notes[it].finger }
        marks[m] = KeyMark(handColor(hand), finger = finger)
    }
    for ((m, f) in s.flashes) {
        // Se a mesma tecla é pedida de novo, a marca de acerto some logo para não confundir.
        if (f.right && m in marks && s.plan.mode == Mode.WAIT && s.practice.waiting) continue
        marks[m] = if (f.right) KeyMark(C.acerto, "✓") else KeyMark(C.feltro, "✕")
    }
    return marks
}

/** Notas descendo até o feltro. [pxPerBeat] é a altura de uma batida. */
private fun DrawScope.drawNotes(s: Session, keys: Keys, height: Float, pxPerBeat: Float, text: TextMeasurer, thick: Boolean) {
    val beat = s.beat
    val p = s.practice
    val top = beat + height / pxPerBeat
    val faded = s.loop
    for (i in p.notes.indices) {
        val n = p.notes[i]
        if (n.start > top) break
        if (n.end < beat || n.midi !in keys.range) continue
        val black = isBlack(n.midi)
        val w = if (thick) keys.keyWidth(n.midi) * 0.86f else keys.unit * (if (black) 0.76f else 0.94f)
        val x = keys.center(n.midi) - w / 2
        val y1 = height - ((n.start - beat) * pxPerBeat).toFloat()
        val y0 = height - ((n.end - beat) * pxPerBeat).toFloat() + 2.dp.toPx()
        val h = maxOf(y1 - y0, 6.dp.toPx())
        val r = CornerRadius(if (thick) 7.dp.toPx() else 4.dp.toPx())
        var color = when (p.states[i]) {
            NoteState.MISSED -> C.painel
            NoteState.HIT -> if (p.mode == Mode.LISTEN) handColor(n.hand, black && !thick) else C.acerto
            NoteState.PENDING -> handColor(n.hand, black && !thick)
        }
        if (faded != null && n.start !in faded.start..(faded.endInclusive - 1e-6)) color = color.copy(alpha = 0.3f)
        if (n.loud == false) {
            drawRoundRect(color.copy(alpha = 0.35f), Offset(x, y0), Size(w, h), r)
            drawRoundRect(color, Offset(x, y0), Size(w, h), r, Stroke(1.5.dp.toPx()))
        } else drawRoundRect(color, Offset(x, y0), Size(w, h), r)
        val f = n.finger ?: continue
        val l = text.measure("$f", small(T.strong, if (thick) 16 else 13).copy(color = if (n.loud == false || p.states[i] == NoteState.MISSED) C.marfim else C.ebano))
        if (l.size.width <= w + 2 && l.size.height <= h + 4.dp.toPx() && y1 <= height + h) {
            drawText(l, topLeft = Offset(x + (w - l.size.width) / 2, minOf(y1, height) - l.size.height - 3.dp.toPx()))
        }
    }
}

private fun DrawScope.drawGrid(s: Session, keys: Keys, height: Float, pxPerBeat: Float, text: TextMeasurer?) {
    for (m in keys.range) if (m % 12 == 0 || m % 12 == 5) drawLine(C.painel.copy(alpha = 0.6f), Offset(keys.left(m), 0f), Offset(keys.left(m), height), 1.dp.toPx())
    val last = s.score.bars
    var bar = maxOf(1, s.score.barAt(s.beat))
    while (bar <= last + 1) {
        val y = height - ((s.score.barStart(bar) - s.beat) * pxPerBeat).toFloat()
        if (y < 0) break
        if (y <= height) {
            drawLine(C.painel, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx())
            if (text != null && bar <= last) {
                val l = text.measure("Compasso $bar", T.note.copy(color = C.rosa))
                drawText(l, topLeft = Offset(10.dp.toPx(), y - l.size.height - 2.dp.toPx()))
            }
        }
        bar++
    }
}

/** Passo a passo: teclado ampliado, com nomes e dedos. */
@Composable
fun StepsView(s: Session, range: IntRange, naming: Naming, modifier: Modifier, down: (Int) -> Unit, up: (Int) -> Unit) = Column(modifier) {
    val text = rememberTextMeasurer(64)
    Canvas(Modifier.weight(0.38f).fillMaxWidth()) {
        drawRect(C.fundo)
        val keys = Keys(range, size.width)
        clipRect { drawNotes(s, keys, size.height, 44.dp.toPx(), text, true) }
    }
    Keyboard(range, keyMarks(s), naming, Modifier.weight(0.62f).fillMaxWidth(), s.score.flats, down, up)
}

/** Cascata: a música inteira caindo sobre as 88 teclas. */
@Composable
fun CascadeView(s: Session, ahead: Int, modifier: Modifier, down: (Int) -> Unit, up: (Int) -> Unit) = Column(modifier) {
    val text = rememberTextMeasurer(64)
    Canvas(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "Notas descendo sobre o piano inteiro" }) {
        drawRect(C.fundo)
        val keys = Keys(FULL, size.width)
        val px = (size.height / (ahead * s.bpm / 60)).toFloat()
        clipRect {
            drawGrid(s, keys, size.height, px, text)
            drawNotes(s, keys, size.height, px, text, false)
            // Brilho onde a nota encosta.
            for ((m, hand) in s.lit()) {
                if (s.practice.mode == Mode.WAIT && !s.practice.waiting) continue
                val c = Offset(keys.center(m), size.height)
                val r = 34.dp.toPx()
                drawCircle(Brush.radialGradient(listOf(C.marfim, handColor(hand).copy(alpha = 0.8f), Color.Transparent), c, r), r, c)
            }
        }
    }
    Keyboard(FULL, keyMarks(s), null, Modifier.fillMaxWidth().height(100.dp), s.score.flats, down, up)
}

private class Glyph(data: String) { val path: Path by lazy { PathParser().parsePathString(data).toPath() } }
private object G {
    val treble = Glyph(Glyphs.G_CLEF); val bass = Glyph(Glyphs.F_CLEF); val sharp = Glyph(Glyphs.SHARP); val flat = Glyph(Glyphs.FLAT)
    val whole = Glyph(Glyphs.WHOLE); val half = Glyph(Glyphs.HALF); val black = Glyph(Glyphs.BLACK)
    val up8 = Glyph(Glyphs.FLAG_8_UP); val down8 = Glyph(Glyphs.FLAG_8_DOWN); val up16 = Glyph(Glyphs.FLAG_16_UP); val down16 = Glyph(Glyphs.FLAG_16_DOWN)
}

private fun DrawScope.glyph(g: Glyph, x: Float, y: Float, space: Float, color: Color) = withTransform({ translate(x, y); scale(space / 10f, space / 10f, Offset.Zero) }) {
    drawPath(g.path, color)
}

/** Partitura que anda: a nota do momento fica no primeiro terço da tela. */
@Composable
fun ScoreView(s: Session, naming: Naming, names: Boolean, modifier: Modifier) {
    val text = rememberTextMeasurer(64)
    val score = s.score
    val two = remember(score) { score.hands.size == 2 || score.notes.any { it.midi < 55 } }
    // Distância mínima entre notas: passagens rápidas precisam de mais espaço por batida.
    val quickest = remember(score) {
        val gaps = score.notes.map { it.start }.distinct().zipWithNext { a, b -> b - a }.sorted()
        gaps.getOrNull(gaps.size / 20) ?: 1.0
    }
    Canvas(modifier.semantics { contentDescription = "Partitura" }) {
        drawRect(C.marfim)
        s.version
        val sp = size.height / (if (two) 21f else 15f)
        val line = 1.2.dp.toPx()
        val clefs = sp * 5f
        val px = maxOf(56.dp.toPx(), (sp * 2.6f / quickest).toFloat()).coerceAtMost(sp * 26)
        val now = clefs + (size.width - clefs) * 0.2f
        fun x(beat: Double) = now + ((beat - s.beat) * px).toFloat()
        val trebleBottom = if (two) sp * 7.6f else sp * 9f // linha do Mi4
        val bassBottom = sp * 16.4f // linha do Sol2
        fun staff(bottom: Float) { for (i in 0..4) drawLine(C.ebano, Offset(16.dp.toPx(), bottom - i * sp), Offset(size.width, bottom - i * sp), line) }
        staff(trebleBottom)
        if (two) staff(bassBottom)

        val p = s.practice
        val chord = if (p.mode == Mode.WAIT) p.chord().toSet() else p.notes.indices.filter { s.beat >= p.notes[it].start - 0.02 && s.beat < p.notes[it].end - 0.02 }.toSet()
        clipRect(left = clefs) {
            if (chord.isNotEmpty() && s.showsTarget()) {
                val cx = x(p.notes[chord.first()].start)
                drawRoundRect(C.latao, Offset(cx - sp * 1.5f, sp * 0.4f), Size(sp * 3f, size.height - sp * (if (names) 2.6f else 0.8f)), CornerRadius(6.dp.toPx()))
                staffPiece(cx - sp * 1.5f, cx + sp * 1.5f, trebleBottom, sp, line)
                if (two) staffPiece(cx - sp * 1.5f, cx + sp * 1.5f, bassBottom, sp, line)
            }
            var bar = maxOf(1, score.barAt(s.beat - 4 * score.beatsPerBar))
            while (bar <= score.bars + 1) {
                val bx = x(score.barStart(bar)) - sp * 1.4f
                if (bx > size.width) break
                drawLine(C.ebano, Offset(bx, trebleBottom - 4 * sp), Offset(bx, if (two) bassBottom else trebleBottom), line)
                bar++
            }
            val visible = p.notes.indices.filter { val nx = x(p.notes[it].start); nx > clefs - 4 * sp && nx < size.width + 2 * sp }
            for (g in visible.groupBy { Triple(p.notes[it].start, two && p.notes[it].hand == Hand.LEFT, p.notes[it].length.coerceAtMost(4.0)) }.values) {
                stemGroup(g.map { p.notes[it] }, g.map { p.states[it] }, x(p.notes[g[0]].start), if (two && p.notes[g[0]].hand == Hand.LEFT) bassBottom else trebleBottom, two && p.notes[g[0]].hand == Hand.LEFT, sp, score.flats, line)
            }
            for (g in visible.groupBy { p.notes[it].start }.values) {
                val f = g.filter { p.notes[it].hand == Hand.RIGHT || !two }.mapNotNull { p.notes[it].finger }
                if (f.isNotEmpty() && f.size < 4) {
                    val l = text.measure(f.sorted().reversed().joinToString("\n"), small(T.strong, 14).copy(color = C.laca))
                    drawText(l, topLeft = Offset(x(p.notes[g[0]].start) - l.size.width / 2, sp * 0.6f))
                }
            }
            if (names && chord.isNotEmpty() && s.showsTarget()) {
                val l = text.measure(chord.sortedBy { p.notes[it].midi }.joinToString(" ") { noteName(p.notes[it].midi, naming, score.flats) }, T.strong.copy(color = C.laca))
                drawText(l, topLeft = Offset((x(p.notes[chord.first()].start) - l.size.width / 2).coerceAtLeast(clefs), size.height - l.size.height - 6.dp.toPx()))
            }
        }
        glyph(G.treble, 24.dp.toPx(), trebleBottom - sp, sp, C.ebano)
        if (two) glyph(G.bass, 24.dp.toPx(), bassBottom - 3 * sp, sp, C.ebano)
    }
}

private fun DrawScope.staffPiece(a: Float, b: Float, bottom: Float, sp: Float, line: Float) {
    for (i in 0..4) drawLine(C.ebano, Offset(a, bottom - i * sp), Offset(b, bottom - i * sp), line)
}

private val E4 = staffStep(64, false)
private val G2 = staffStep(43, false)

/** Notas de mesma duração tocadas juntas, com uma haste só. */
private fun DrawScope.stemGroup(notes: List<Note>, states: List<NoteState>, x: Float, bottom: Float, bass: Boolean, sp: Float, flats: Boolean, line: Float) {
    val base = if (bass) G2 else E4
    val steps = notes.map { staffStep(it.midi, flats) - base }
    val head = sp * 1.18f
    val length = notes[0].length
    val color = when {
        states.all { it == NoteState.HIT } -> C.acerto
        states.any { it == NoteState.MISSED } -> C.feltro
        else -> C.ebano
    }
    val up = (steps.max() + steps.min()) / 2f < 4f
    val sorted = notes.indices.sortedBy { steps[it] }
    var shifted = false
    for ((k, i) in sorted.withIndex()) {
        val y = bottom - steps[i] * sp / 2
        // Vizinhas na pauta não cabem do mesmo lado da haste.
        shifted = k > 0 && steps[i] - steps[sorted[k - 1]] == 1 && !shifted
        val hx = x - head / 2 + if (shifted) head else 0f
        for (l in (if (steps[i] < 0) (-2 downTo steps[i] step 2).toList() else emptyList()) + (if (steps[i] > 8) (10..steps[i] step 2).toList() else emptyList()))
            drawLine(C.ebano, Offset(hx - sp * 0.4f, bottom - l * sp / 2), Offset(hx + head + sp * 0.4f, bottom - l * sp / 2), line)
        glyph(if (length >= 3.9) G.whole else if (length >= 1.9) G.half else G.black, hx, y, sp, if (states[i] == NoteState.PENDING) C.ebano else color)
        if (isBlack(notes[i].midi)) glyph(if (flats) G.flat else G.sharp, hx - sp * 1.3f, y, sp, C.ebano)
        val dotted = listOf(3.0, 1.5, 0.75).any { Math.abs(length - it) < 0.08 }
        if (dotted) drawCircle(C.ebano, sp * 0.2f, Offset(hx + head + sp * 0.5f, y - if (steps[i] % 2 == 0) sp / 2 else 0f))
    }
    if (length >= 3.9) return
    val sx = if (up) x + head / 2 - line / 2 else x - head / 2 + line / 2
    val y0 = bottom - (if (up) steps.min() else steps.max()) * sp / 2
    val y1 = bottom - (if (up) steps.max() else steps.min()) * sp / 2 + (if (up) -3.5f else 3.5f) * sp
    drawLine(color, Offset(sx, y0), Offset(sx, y1), line * 1.2f, StrokeCap.Butt)
    val flag = if (length < 0.4) (if (up) G.up16 else G.down16) else if (length < 0.95) (if (up) G.up8 else G.down8) else return
    glyph(flag, sx, y1, sp, color)
}
