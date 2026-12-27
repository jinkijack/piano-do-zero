package app.pianodozero.core

import kotlin.math.abs

/** Como escrever os nomes das notas. */
enum class Naming { DO_RE_MI, C_D_E }

const val MIDDLE_C = 60
const val LOWEST = 21
const val HIGHEST = 108

private val WHITE = intArrayOf(0, 2, 4, 5, 7, 9, 11)
private val LATIN = arrayOf("Dó", "Ré", "Mi", "Fá", "Sol", "Lá", "Si")
private val LETTERS = arrayOf("C", "D", "E", "F", "G", "A", "B")

fun pitchClass(midi: Int) = Math.floorMod(midi, 12)
fun isBlack(midi: Int) = pitchClass(midi) !in WHITE

/** Conta só as teclas brancas. Uma preta tem o índice da branca à sua esquerda. */
fun whiteIndex(midi: Int) = Math.floorDiv(midi, 12) * 7 + WHITE.count { it <= pitchClass(midi) } - 1

/** Posição na pauta: igual a [whiteIndex], mas uma preta escrita com bemol fica na linha da branca à direita. */
fun staffStep(midi: Int, flats: Boolean) = whiteIndex(midi) + if (flats && isBlack(midi)) 1 else 0

fun noteName(midi: Int, naming: Naming = Naming.DO_RE_MI, flats: Boolean = false): String {
    val names = if (naming == Naming.DO_RE_MI) LATIN else LETTERS
    return names[Math.floorMod(staffStep(midi, flats), 7)] + if (!isBlack(midi)) "" else if (flats) "♭" else "♯"
}

/** "Dó", "Dó e Mi", "Dó, Mi e Sol". */
fun joinNames(names: List<String>) =
    if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString(", ") + " e " + names.last()

/** Para que lado ir quando a tecla tocada não é a esperada: uma chamada curta e a explicação. */
fun directionHint(played: Int, target: Int, naming: Naming = Naming.DO_RE_MI, flats: Boolean = false): Pair<String, String> {
    val name = noteName(target, naming, flats)
    val side = if (target > played) "à direita" else "à esquerda"
    val toward = if (target > played) "a direita" else "a esquerda"
    if (pitchClass(played) == pitchClass(target)) return "O $name certo fica mais $side" to "É a mesma nota, em outra região do piano."
    val heard = "Você tocou ${noteName(played, naming, flats)}."
    if (isBlack(played) != isBlack(target)) {
        val kind = if (isBlack(target)) "uma tecla preta" else "uma tecla branca"
        return "Procure $kind mais $side" to "$heard O $name é $kind."
    }
    if (isBlack(target)) return "Vá para outra preta, mais $side" to "$heard O $name fica mais $side."
    val steps = abs(whiteIndex(target) - whiteIndex(played))
    return if (steps == 1) "Vá uma tecla para $toward" to "$heard O $name é a próxima branca $side."
    else "Vá $steps teclas para $toward" to "$heard O $name está $steps brancas $side."
}

/** Onde fica cada branca em relação aos grupos de pretas. */
fun landmark(midi: Int): String = when (pitchClass(midi)) {
    0 -> "fica logo à esquerda do grupo de 2 pretas"
    2 -> "fica entre as duas pretas do grupo de 2"
    4 -> "fica logo à direita do grupo de 2 pretas"
    5 -> "fica logo à esquerda do grupo de 3 pretas"
    7 -> "fica entre a primeira e a segunda preta do grupo de 3"
    9 -> "fica entre a segunda e a terceira preta do grupo de 3"
    11 -> "fica logo à direita do grupo de 3 pretas"
    1, 3 -> "é uma preta do grupo de 2"
    else -> "é uma preta do grupo de 3"
}
