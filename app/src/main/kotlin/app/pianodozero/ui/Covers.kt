package app.pianodozero.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pianodozero.Store
import app.pianodozero.UserSong
import app.pianodozero.core.EXPEDITION
import app.pianodozero.core.Hand
import app.pianodozero.core.Score

private class Sky(val sky: Color, val far: Color, val near: Color, val sun: Color)

private val SKIES = mapOf(
    "noite" to Sky(Color(0xFF7A2C4A), Color(0xFF4A1A34), Color(0xFF341226), Color(0xFFF3C79A)),
    "mar" to Sky(Color(0xFF3A4A80), Color(0xFF26345F), Color(0xFF1A2546), Color(0xFFF0A07A)),
    "Lumière" to Sky(Color(0xFF2B7A78), Color(0xFF1D5552), Color(0xFF123B3A), Color(0xFFF6E3A8)),
    "Alicia" to Sky(Color(0xFF4F3F8C), Color(0xFF352A63), Color(0xFF231B45), Color(0xFFD9B6E6)),
    "Gustave" to Sky(Color(0xFF8A5A24), Color(0xFF5E3B16), Color(0xFF3F270E), Color(0xFFF6D9A0)),
    "Une vie à rêver" to Sky(Color(0xFF3A4A80), Color(0xFF26345F), Color(0xFF1A2546), Color(0xFFF0A07A)),
)

/** Paisagem: capa das músicas da trilha e uma das opções para músicas da pessoa. */
@Composable
fun Landscape(name: String, modifier: Modifier, corner: Dp = 10.dp) = Canvas(modifier.clip(RoundedCornerShape(corner))) {
    val s = SKIES[name] ?: SKIES.getValue("noite")
    val w = size.width
    val h = size.height
    drawRect(s.sky)
    drawCircle(s.sun, h * 0.2f, Offset(w * 0.66f, h * 0.42f))
    drawPath(Path().apply { moveTo(0f, h * 0.75f); lineTo(w * 0.28f, h * 0.44f); lineTo(w * 0.62f, h * 0.82f); lineTo(w * 0.62f, h); lineTo(0f, h); close() }, s.far)
    drawPath(Path().apply { moveTo(w * 0.2f, h); lineTo(w * 0.5f, h * 0.74f); lineTo(w * 0.72f, h * 0.54f); lineTo(w, h * 0.78f); lineTo(w, h); close() }, s.near)
}

/** As primeiras notas da própria música, como num rolo de pianola. */
@Composable
fun NotesCover(score: Score, modifier: Modifier, corner: Dp = 10.dp) {
    val notes = remember(score) {
        val r = score.notes.filter { it.hand == Hand.RIGHT }.ifEmpty { score.notes }.groupBy { it.start }.values.map { g -> g.maxBy { it.midi } }.take(18)
        val l = r.lastOrNull()?.start ?: 0.0
        r + score.notes.filter { it.hand == Hand.LEFT && it.start <= l && r.none { n -> n === it } }.take(14)
    }
    Canvas(modifier.clip(RoundedCornerShape(corner))) {
        drawRect(C.fundo)
        if (notes.isEmpty()) return@Canvas
        val lo = notes.minOf { it.midi }
        val hi = notes.maxOf { it.midi }
        val end = notes.maxOf { minOf(it.end, it.start + 2) }
        val px = size.width * 0.06f
        val py = size.height * 0.18f
        val bar = minOf(size.height * 0.1f, 12.dp.toPx())
        for (n in notes) {
            val x = px + (n.start / end * (size.width - 2 * px)).toFloat()
            val w = maxOf(bar * 0.8f, (minOf(n.length, 2.0) / end * (size.width - 2 * px)).toFloat() * 0.86f)
            val y = size.height - py - bar - (n.midi - lo).toFloat() / maxOf(1, hi - lo) * (size.height - 2 * py - bar)
            drawRoundRect(handColor(n.hand), Offset(x, y), Size(w, bar), CornerRadius(bar * 0.3f))
        }
    }
}

@Composable
fun PhotoCover(bitmap: Bitmap, modifier: Modifier, corner: Dp = 10.dp) =
    Image(remember(bitmap) { bitmap.asImageBitmap() }, null, modifier.clip(RoundedCornerShape(corner)), contentScale = ContentScale.Crop)

/** Capa de qualquer música, do catálogo ou da pessoa. */
@Composable
fun Cover(store: Store, id: String, modifier: Modifier, corner: Dp = 10.dp) {
    val mine: UserSong? = store.mine.firstOrNull { it.id == id }
    val photo = remember(mine?.cover) { mine?.let { store.photo(it.cover) } }
    when {
        photo != null -> PhotoCover(photo, modifier, corner)
        mine != null && mine.cover in SKIES -> Landscape(mine.cover, modifier, corner)
        id in EXPEDITION -> Landscape(id, modifier, corner)
        else -> NotesCover(remember(id) { store.score(id, false) }, modifier, corner)
    }
}
