package app.pianodozero.core

enum class Level(val label: String) { BEGINNER("Iniciante"), MEDIUM("Médio"), ADVANCED("Avançado") }

/** Um pedido de "ache a tecla". [accept] são as classes de altura que servem. */
data class FindStep(
    val ask: String,
    val accept: Set<Int>,
    val tip: String,
    /** Acende a resposta desde o começo. */
    val show: Boolean = false,
    /** Exige uma tecla diferente da resposta anterior. */
    val other: Boolean = false,
)

data class Lesson(
    val id: String,
    val level: Level,
    val group: String,
    val title: String,
    /** Uma frase para a lista. */
    val about: String,
    /** Título e texto da tela "antes de tocar". */
    val before: String,
    val how: String,
    val score: Score? = null,
    val steps: List<FindStep> = emptyList(),
    /** Só na partitura, sem teclas com nome. */
    val reading: Boolean = false,
    /** Sem os nomes das notas. */
    val nameless: Boolean = false,
    val mode: Mode = Mode.WAIT,
)

private const val TIP2 = "O grupo de 2 tem só duas pretas juntas."
private const val TIP3 = "O grupo de 3 tem três pretas juntas."
private fun ask(name: String, pc: Int, show: Boolean = false, other: Boolean = false, text: String = "Toque um $name") =
    FindStep(text, setOf(pc), "O $name ${landmark(pc)}.", show, other)

private const val ODE_A1 = "E4=3 E4=3 F4=4 G4=5 G4=5 F4=4 E4=3 D4=2 C4=1 C4=1 D4=2 E4=3 E4/1.5=3 D4/0.5=2 D4/2=2"
private const val ODE_A2 = "E4=3 E4=3 F4=4 G4=5 G4=5 F4=4 E4=3 D4=2 C4=1 C4=1 D4=2 E4=3 D4/1.5=2 C4/0.5=1 C4/2=1"
private const val ODE_B =
    "D4=2 D4=2 E4=3 C4=1 D4=2 E4/0.5=3 F4/0.5=4 E4=3 C4=1 D4=2 E4/0.5=3 F4/0.5=4 E4=3 D4=2 C4=1 D4=2 G4/2=5"
internal const val ODE = "$ODE_A1 $ODE_A2 $ODE_B $ODE_A2"

private const val CH_C = "C3+E3+G3"
private const val CH_G = "B2+D3+G3"
private const val SCALE_R = "C4/0.5=1 D4/0.5=2 E4/0.5=3 F4/0.5=1 G4/0.5=2 A4/0.5=3 B4/0.5=4 C5/0.5=5 B4/0.5=4 A4/0.5=3 G4/0.5=2 F4/0.5=1 E4/0.5=3 D4/0.5=2 C4/1=1"
private const val SCALE_L = "C3/0.5=5 D3/0.5=4 E3/0.5=3 F3/0.5=2 G3/0.5=1 A3/0.5=3 B3/0.5=2 C4/0.5=1 B3/0.5=2 A3/0.5=3 G3/0.5=1 F3/0.5=2 E3/0.5=3 D3/0.5=4 C3/1=5"

private fun right(text: String, bpm: Double = 90.0, bar: Double = 4.0) = Score(line(text), bpm, bar)
private fun both(r: String, l: String, bpm: Double = 80.0, bar: Double = 4.0) = Score(line(r) + line(l, Hand.LEFT), bpm, bar)

val LESSONS: List<Lesson> = listOf(
    Lesson(
        "grupos", Level.BEGINNER, "Mapa do teclado", "Grupos de teclas pretas", "O mapa que se repete no piano inteiro.",
        "As pretas são o mapa", "Elas aparecem em grupos de 2 e de 3, no piano inteiro. É por elas que você sabe onde está.",
        steps = listOf(
            FindStep("Toque uma preta de um grupo de 2", setOf(1, 3), TIP2),
            FindStep("Agora, uma preta de um grupo de 3", setOf(6, 8, 10), TIP3),
            FindStep("Toque a outra preta do grupo de 2", setOf(1, 3), "$TIP2 Toque a que você ainda não tocou."),
            FindStep("Toque a preta do meio de um grupo de 3", setOf(8), "É a segunda das três pretas juntas."),
        ),
    ),
    Lesson(
        "do", Level.BEGINNER, "Mapa do teclado", "Encontre o Dó", "A tecla que serve de referência para todas as outras.",
        "O Dó mora ao lado das 2 pretas", "É a branca logo à esquerda de um grupo de 2 pretas. O Fá é a branca logo à esquerda de um grupo de 3.",
        steps = listOf(
            ask("Dó", 0, show = true, text = "Este é o Dó. Toque nele"),
            ask("Dó", 0, other = true, text = "Toque outro Dó, em outra região"),
            ask("Fá", 5, show = true, text = "Este é o Fá. Toque nele"),
            ask("Dó", 0, text = "Volte para um Dó"),
            ask("Fá", 5, text = "Agora um Fá, sem a tecla acesa"),
        ),
    ),
    Lesson(
        "sete", Level.BEGINNER, "Mapa do teclado", "As sete notas", "Dó, Ré, Mi, Fá, Sol, Lá, Si, e começa de novo.",
        "São só sete nomes", "Para a direita, as brancas são Dó, Ré, Mi, Fá, Sol, Lá, Si. Depois do Si vem outro Dó.",
        steps = listOf("Dó" to 0, "Ré" to 2, "Mi" to 4, "Fá" to 5, "Sol" to 7, "Lá" to 9, "Si" to 11).map { (n, p) -> ask(n, p, show = true) } +
            listOf(ask("Mi", 4, text = "Agora sem ajuda: toque um Mi"), ask("Sol", 7), ask("Ré", 2), ask("Lá", 9), ask("Si", 11)),
    ),
    Lesson(
        "cinco", Level.BEGINNER, "Cinco dedos", "Um dedo por tecla", "A posição em que quase toda música começa.",
        "Mão no lugar, polegar no Dó", "Um dedo em cada tecla branca, de Dó a Sol. Dedos curvos, como se segurassem uma bolinha.",
        right("C4=1 D4=2 E4=3 F4=4 G4/2=5 G4/2=5 F4=4 E4=3 D4=2 C4=1 C4/2=1 C4/2=1"),
    ),
    Lesson(
        "saltos", Level.BEGINNER, "Cinco dedos", "Passos e saltos", "Tecla vizinha ou pulando uma.",
        "Só o dedo muda", "Às vezes a próxima nota é a vizinha, às vezes pula uma. A mão fica parada no lugar.",
        right("C4=1 D4=2 C4/2=1 C4=1 E4=3 C4/2=1 E4=3 F4=4 G4/2=5 G4=5 E4=3 C4/2=1 C4=1 E4=3 G4/2=5 G4=5 E4=3 C4/2=1"),
    ),
    Lesson(
        "longas", Level.BEGINNER, "Cinco dedos", "Notas curtas e longas", "O tamanho da barra é o tempo da nota.",
        "Segure até a barra passar", "Barra comprida, nota longa. Segure a tecla enquanto a barra atravessa a linha vermelha.",
        right("E4/2=3 E4/2=3 D4=2 D4=2 C4/2=1 E4=3 F4=4 G4/2=5 F4/0.5=4 E4/0.5=3 D4=2 C4/2=1"),
    ),
    Lesson(
        "ode1", Level.BEGINNER, "Primeira música", "Ode à Alegria, frase 1", "Sua primeira melodia, com cinco dedos.",
        "Mão no lugar, polegar no Dó", "A melodia de Beethoven cabe nos seus cinco dedos. Ela começa no Mi, com o dedo 3.",
        right(ODE_A1, 100.0),
    ),
    Lesson(
        "ode2", Level.BEGINNER, "Primeira música", "Ode à Alegria, frase 2", "Quase igual à primeira, com outro final.",
        "Só o final muda", "O começo você já sabe. Desta vez, a frase termina descansando no Dó.",
        right(ODE_A2, 100.0),
    ),
    Lesson(
        "ode", Level.BEGINNER, "Primeira música", "Ode à Alegria completa", "As duas frases e um trecho novo no meio.",
        "Agora a música inteira", "As duas frases, um trecho novo no meio e a segunda frase de volta. A mão não sai do lugar.",
        right(ODE, 100.0),
    ),

    Lesson(
        "acorde", Level.MEDIUM, "Acordes", "Seu primeiro acorde", "Dó, Mi e Sol tocados juntos.",
        "Três notas ao mesmo tempo", "Dedos 1, 3 e 5 em Dó, Mi e Sol. Desça os três juntos, com o peso do braço, sem força nos dedos.",
        right("C4/2=1 E4/2=3 G4/2=5 r/2 C4+E4/4=1,3 E4+G4/4=3,5 C4+E4+G4/4=1,3,5 C4+E4+G4/4=1,3,5", 80.0),
    ),
    Lesson(
        "dosol", Level.MEDIUM, "Acordes", "Dó maior e Sol maior", "Os dois acordes que mais aparecem.",
        "Só dois dedos andam", "De Dó para Sol, o dedo 5 fica no Sol. O polegar desce para o Si e o dedo 2 vai para o Ré.",
        right("C4+E4+G4/4=1,3,5 C4+E4+G4/4=1,3,5 B3+D4+G4/4=1,2,5 B3+D4+G4/4=1,2,5 C4+E4+G4/4=1,3,5 B3+D4+G4/4=1,2,5 C4+E4+G4/4=1,3,5", 80.0),
    ),
    Lesson(
        "trocar", Level.MEDIUM, "Acordes", "Trocar de acorde sem parar", "Chegar no próximo acorde sem quebrar o tempo.",
        "Prepare a mão antes", "Entra o Fá maior: Dó, Fá e Lá. Olhe para o próximo acorde enquanto o atual ainda soa.",
        right("C4+E4+G4/2=1,3,5 C4+E4+G4/2=1,3,5 C4+F4+A4/2=1,3,5 C4+F4+A4/2=1,3,5 B3+D4+G4/2=1,2,5 B3+D4+G4/2=1,2,5 C4+E4+G4/4=1,3,5 C4+F4+A4/2=1,3,5 B3+D4+G4/2=1,2,5 C4+E4+G4/4=1,3,5", 80.0),
    ),
    Lesson(
        "esquerda", Level.MEDIUM, "Duas mãos", "Mão esquerda sozinha", "O mindinho no Dó, o polegar no Sol.",
        "Agora a outra mão", "Na esquerda os números se invertem: 5 é o mindinho, no Dó, e 1 é o polegar, no Sol.",
        Score(line("C3=5 D3=4 E3=3 F3=2 G3/2=1 G3/2=1 F3=2 E3=3 D3=4 E3=3 C3/4=5 C3=5 G3=1 E3=3 G3=1 C3=5 G3=1 C3/2=5", Hand.LEFT), 90.0),
    ),
    Lesson(
        "acordes2", Level.MEDIUM, "Duas mãos", "Melodia com acordes", "A direita canta e a esquerda acompanha.",
        "Rosa é a esquerda", "A esquerda segura um acorde por compasso, a direita toca a Ode à Alegria. Treine cada mão sozinha se precisar.",
        both(
            "$ODE_A1 $ODE_A2",
            "$CH_C/4=5,3,1 $CH_G/4=5,3,1 $CH_C/4=5,3,1 $CH_G/4=5,3,1 $CH_C/4=5,3,1 $CH_G/4=5,3,1 $CH_C/4=5,3,1 $CH_G/2=5,3,1 $CH_C/2=5,3,1",
        ),
    ),
    Lesson(
        "clave", Level.MEDIUM, "Leitura", "A clave de Sol", "As primeiras notas escritas na pauta.",
        "A pauta é um mapa deitado", "Quanto mais alta a nota no papel, mais à direita no piano. O Sol fica na segunda linha, onde a clave se enrola.",
        right("G4/2=5 G4/2=5 E4/2=3 G4/2=5 F4/2=4 G4/2=5 E4/4=3 D4/2=2 E4/2=3 C4/2=1 D4/2=2 E4=3 F4=4 G4/2=5 C4/4=1", 80.0), reading = true,
    ),
    Lesson(
        "semnomes", Level.MEDIUM, "Leitura", "Ler sem os nomes das notas", "Só a pauta e o seu piano.",
        "Agora sem legenda", "Siga o desenho: nota vizinha é tecla vizinha, e de linha para linha pula uma tecla.",
        right("C4=1 E4=3 G4/2=5 F4=4 D4=2 E4/2=3 G4=5 F4=4 E4=3 D4=2 C4/2=1 G4/2=5 E4=3 F4=4 D4=2 E4=3 C4/4=1", 80.0), reading = true, nameless = true,
    ),

    Lesson(
        "pedal", Level.ADVANCED, "Técnica", "Arpejos com pedal", "Notas soltas que soam como um acorde.",
        "O pedal junta as notas", "Pise no pedal da direita no começo de cada compasso e solte só quando a nota do próximo já soou.",
        both(
            "r/1 G4/0.5=1 C5/0.5=2 E5/0.5=4 C5/0.5=2 G4=1 r/1 A4/0.5=1 C5/0.5=2 F5/0.5=5 C5/0.5=2 A4=1 r/1 G4/0.5=1 B4/0.5=2 D5/0.5=4 B4/0.5=2 G4=1 r/1 G4/0.5=1 C5/0.5=2 E5/0.5=4 C5/0.5=2 G4=1",
            "C3/0.5=5 G3/0.5=2 r/3 F2/0.5=5 C3/0.5=2 r/3 G2/0.5=5 D3/0.5=2 r/3 C3/0.5=5 G3/0.5=2 r/3", 72.0,
        ),
    ),
    Lesson(
        "escalas", Level.ADVANCED, "Técnica", "Escalas em duas mãos", "Dó maior, com o polegar passando por baixo.",
        "O polegar passa por baixo", "Na direita, 1-2-3 e o polegar passa para o Fá. Na esquerda, 5-4-3-2-1 e o dedo 3 passa por cima para o Lá.",
        both("$SCALE_R $SCALE_R", "$SCALE_L $SCALE_L", 60.0),
    ),
    Lesson(
        "dinamica", Level.ADVANCED, "Técnica", "Forte e suave: dinâmica", "A mesma frase, com duas intensidades.",
        "Mais peso, não mais velocidade", "Toque forte onde a barra é cheia e suave onde ela é clara. O app compara o volume das duas.",
        right("f:C4=1 f:D4=2 f:E4=3 f:F4=4 f:G4/4=5 p:G4=5 p:F4=4 p:E4=3 p:D4=2 p:C4/4=1 f:C4=1 f:E4=3 f:G4/2=5 p:C4=1 p:E4=3 p:G4/2=5 f:G4=5 f:F4=4 p:E4=3 p:D4=2 p:C4/4=1", 84.0),
    ),
    Lesson(
        "ritmos", Level.ADVANCED, "Independência", "Ritmos diferentes em cada mão", "Colcheias embaixo, notas longas em cima.",
        "A esquerda não para", "A esquerda toca duas notas por batida o tempo todo. Comece só com ela, depois junte a direita.",
        both(
            "E4/2=3 G4/2=5 F4/1.5=4 E4/0.5=3 D4/2=2 D4/2=2 F4/2=4 E4/1.5=3 D4/0.5=2 C4/2=1",
            "C3/0.5=5 G3/0.5=1 E3/0.5=3 G3/0.5=1 C3/0.5=5 G3/0.5=1 E3/0.5=3 G3/0.5=1 B2/0.5=5 G3/0.5=1 D3/0.5=3 G3/0.5=1 B2/0.5=5 G3/0.5=1 D3/0.5=3 G3/0.5=1 " +
                "B2/0.5=5 G3/0.5=1 D3/0.5=3 G3/0.5=1 B2/0.5=5 G3/0.5=1 D3/0.5=3 G3/0.5=1 C3/0.5=5 G3/0.5=1 E3/0.5=3 G3/0.5=1 C3/2=5", 72.0,
        ),
    ),
)

/** Exercício com as notas que a pessoa mais troca: cada par vai e volta. */
fun confusionDrill(pairs: List<Confusion>): Score {
    val notes = mutableListOf<Int>()
    for (c in pairs.take(3)) {
        val a = 60 + pitchClass(c.expected)
        val b = 60 + pitchClass(c.played)
        notes += listOf(a, b, a, a, b, a, b, a)
    }
    return withFingers(Score(notes.mapIndexed { i, m -> Note(m, i.toDouble(), 1.0) }, 80.0))
}
