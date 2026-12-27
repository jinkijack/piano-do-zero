package app.pianodozero.core

import kotlin.math.abs
import kotlin.math.roundToInt

/** O que a tela diz durante a prática. */
data class Say(val title: String, val detail: String, val tone: Tone = Tone.ASK)
enum class Tone { ASK, RIGHT, WRONG, NOISE }

/** Transforma as regras da prática em frases. */
class Coach(private val practice: Practice, private val naming: Naming, private val nameless: Boolean = false) {
    private val notes = practice.notes
    private val flats = practice.score.flats
    private fun name(midi: Int) = noteName(midi, naming, flats)
    private fun names(ids: List<Int>) = joinNames(ids.map { name(notes[it].midi) })

    /** O pedido do momento. [speed] em porcentagem. */
    fun prompt(reading: Boolean, speed: Int): Say {
        if (practice.mode == Mode.LISTEN) return Say("Ouça e veja", "As teclas acendem na ordem em que você vai tocar.")
        if (practice.mode == Mode.RHYTHM) return Say("Toque quando a barra encostar", "Velocidade $speed%. A música não espera.")
        val chord = practice.chord()
        val open = practice.current()
        if (chord.isEmpty()) return Say("Muito bem", "Deixe a última nota soar.")
        if (open.size < chord.size) return Say("Falta ${withArticle(open)}", together(chord))
        val wait = "A música espera por você."
        if (chord.size == 1) {
            val n = notes[chord[0]]
            if (reading) return Say(if (nameless) "Toque a nota marcada" else "Toque o ${name(n.midi)} marcado", "O número em cima da nota é o dedo.")
            val finger = n.finger?.let { " com o dedo $it" } ?: ""
            val loud = when (n.loud) { true -> "Forte, com o peso do braço."; false -> "Suave, quase sem peso."; null -> wait }
            return Say("Toque ${name(n.midi)}$finger", loud)
        }
        val left = chord.filter { notes[it].hand == Hand.LEFT }
        val right = chord.filter { notes[it].hand == Hand.RIGHT }
        if (left.isNotEmpty() && right.isNotEmpty()) {
            fun part(ids: List<Int>) = if (ids.size > 2) "no acorde" else "no ${names(ids)}"
            return Say("Esquerda ${part(left)}, direita ${part(right)}", "Rosa é a mão esquerda. Amarelo é a direita.")
        }
        return Say("Toque ${names(chord)} juntos", together(chord))
    }

    private fun withArticle(ids: List<Int>) = joinNames(ids.map { "o ${name(notes[it].midi)}" })

    private fun together(chord: List<Int>): String {
        val count = when (chord.size) { 2 -> "as duas teclas juntas"; 3 -> "os três juntos"; else -> "todas juntas" }
        val fingers = chord.mapNotNull { notes[it].finger }
        val oneHand = chord.map { notes[it].hand }.distinct().size == 1
        return if (oneHand && fingers.size == chord.size) "Toque $count: dedos ${joinNames(fingers.sorted().map { "$it" })}." else "Toque $count."
    }

    /** Depois de um acerto: elogio curto e o caminho até a próxima tecla. */
    fun right(hit: PressResult.Hit): Say {
        val n = notes[hit.note]
        if (practice.mode == Mode.RHYTHM) return Say("Isso, ${name(n.midi)}", timing(hit.offset), Tone.RIGHT)
        val next = practice.current()
        val group = notes.indices.filter { abs(notes[it].start - n.start) < 0.02 }
        if (next.isNotEmpty() && next.any { it in group }) return Say("Falta ${withArticle(next)}", together(group))
        val title = if (group.size > 1) "Isso, ${names(group)}" else "Isso, ${name(n.midi)}"
        if (next.size != 1 || group.size != 1) return Say(title, if (next.isEmpty()) "Foi a última." else "Siga para a próxima.", Tone.RIGHT)
        val target = notes[next[0]].midi
        val steps = abs(whiteIndex(target) - whiteIndex(n.midi))
        val side = if (target > n.midi) "à direita" else "à esquerda"
        val path = when {
            target == n.midi -> "A próxima é a mesma tecla."
            isBlack(target) -> "A próxima é uma preta, $side."
            isBlack(n.midi) -> "A próxima é uma branca, $side."
            steps == 1 -> "A próxima é a tecla vizinha, $side."
            else -> "A próxima está $steps teclas $side."
        }
        return Say(title, path, Tone.RIGHT)
    }

    private fun timing(offset: Double) = when {
        offset < -0.16 -> "Um pouco cedo. Espere a barra encostar."
        offset > 0.16 -> "Um pouco tarde. Prepare o próximo dedo."
        else -> "Na hora."
    }

    fun wrong(w: PressResult.Wrong): Say {
        val target = notes[w.target].midi
        if (w.played == target) return Say(if (w.early) "Ainda não" else "Passou da hora", "A nota é essa. Toque quando a barra encostar.", Tone.WRONG)
        if (nameless) return Say("Não é essa", "Compare a altura das duas notas na pauta.", Tone.WRONG)
        val (title, why) = directionHint(w.played, target, naming, flats)
        return Say(title, why, Tone.WRONG)
    }

    companion object {
        val NOISE = Say("Não consegui ouvir a nota", "Aproxime o celular do piano e toque uma tecla de cada vez.", Tone.NOISE)

        /** Observações do resultado: título e explicação. */
        fun report(r: Result, mode: Mode, naming: Naming): List<Pair<String, String>> = buildList {
            r.confusions.entries.sortedByDescending { it.value }.take(2).forEach { (c, times) ->
                val e = noteName(c.expected, naming)
                val p = noteName(c.played, naming)
                val count = if (times == 1) "1 vez" else "$times vezes"
                if (e == p) add("$e em outra região, $count" to "Antes de começar, confira a posição da mão pelo Dó central.")
                else add("$p no lugar de $e, $count" to "O $e ${landmark(c.expected)}. O $p ${landmark(c.played)}.")
            }
            if (mode == Mode.RHYTHM && r.hits > 3) {
                val pct = (abs(r.drift) * 100).roundToInt()
                if (r.drift < -0.1) add("Você correu um pouco" to "Em média, $pct% de batida adiantado. Ouça o metrônomo antes de cada nota.")
                if (r.drift > 0.1) add("Você atrasou um pouco" to "Em média, $pct% de batida atrasado. Já deixe o próximo dedo sobre a tecla.")
                if (abs(r.drift) <= 0.1) add("Ritmo no lugar" to "As notas caíram junto com a música.")
            }
            r.dynamics?.let {
                if (it >= 4) add("Dá para ouvir a diferença" to "As notas fortes soaram ${it.roundToInt()} dB acima das suaves.")
                else add("Forte e suave saíram parecidos" to "Exagere: quase sem som no suave, peso do braço no forte.")
            }
            if (isEmpty()) add(if (r.firstTry == r.total) "Nenhum erro" to "Suba um pouco a velocidade na próxima vez." else "Quase tudo no lugar" to "Repita devagar as notas que faltaram.")
        }
    }
}
