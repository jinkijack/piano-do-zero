package app.pianodozero.core

/**
 * Uma música do catálogo. [file] é um MIDI que vem com o app; sem ele, as notas estão escritas aqui.
 * [bassEvery] diz de quantas em quantas batidas fica um baixo na versão simplificada.
 */
class Song(
    val id: String,
    val title: String,
    val composer: String,
    val composerShort: String,
    val level: Level,
    val bpm: Double,
    val beatsPerBar: Double = 4.0,
    val pickup: Double = 0.0,
    val file: String? = null,
    val bassEvery: Double? = null,
    /** Quantas batidas entram na versão simplificada. */
    val simpleBeats: Double? = null,
    /** Pula a introdução. */
    val skip: Double = 0.0,
    private val simple: (() -> Score)? = null,
    private val complete: (() -> Score)? = null,
) {
    /** [midi] é o conteúdo de [file]. */
    fun complete(midi: ByteArray?): Score = withFingers(whole(midi))

    fun simplified(midi: ByteArray?): Score {
        simple?.let { return withFingers(it()) }
        val all = whole(midi)
        return withFingers(simplify(if (simpleBeats == null) all else all.take(simpleBeats), bassEvery))
    }

    private fun whole(midi: ByteArray?): Score {
        complete?.let { return it() }
        val s = MidiFile.read(requireNotNull(midi))
        return Score(s.notes.filter { it.start >= skip }.map { it.copy(start = it.start - skip) }, bpm, beatsPerBar, pickup)
    }
}

private fun written(bpm: Double, right: String, left: String? = null, bar: Double = 4.0, pickup: Double = 0.0) = {
    Score(line(right) + (left?.let { line(it, Hand.LEFT) } ?: emptyList()), bpm, bar, pickup)
}

// Haydn, Sinfonia nº 94, segundo movimento
private const val HAYDN_1 = "C4/0.5 C4/0.5 E4/0.5 E4/0.5 G4/0.5 G4/0.5 E4 F4/0.5 F4/0.5 D4/0.5 D4/0.5 B3/0.5 B3/0.5 G3"
private const val HAYDN_2 = "C4/0.5 C4/0.5 E4/0.5 E4/0.5 G4/0.5 G4/0.5 E4 C5/0.5 C5/0.5 F#4/0.5 F#4/0.5 G4 r"
private const val HAYDN_L1 = "C3 G3 E3 C3 D3 F3 G2 B2"
private const val HAYDN_L2 = "C3 G3 E3 C3 A2 D3 G2+B2+D3+G3 r"

// Dvořák, Sinfonia nº 9, Largo
private const val LARGO_A = "E4/1.5 G4/0.5 G4/2 E4/1.5 D4/0.5 C4/2 D4 E4 G4 E4 D4/4"
private const val LARGO_B = "E4/1.5 G4/0.5 G4/2 E4/1.5 D4/0.5 C4/2 D4 E4 D4/1.5 C4/0.5 C4/4"
private const val LARGO_C = "A4/1.5 C5/0.5 C5/2 B4 G4 A4/2 A4 C5 B4 G4 A4/4"
private const val LARGO_LA = "C3+G3/4 A2+E3/4 G2+B3/4 G2+F3/4"
private const val LARGO_LB = "C3+G3/4 A2+E3/4 F2+A2/2 G2+B2/2 C3+E3/4"
private const val LARGO_LC = "F2+C3/4 E3+G3/2 F2+C3/2 F2+C3/2 E3+G3/2 F2+C3/4"

// "Ah! vous dirai-je, maman"
private const val STAR_A = "C4 C4 G4 G4 A4 A4 G4/2 F4 F4 E4 E4 D4 D4 C4/2"
private const val STAR_B = "G4 G4 F4 F4 E4 E4 D4/2"
private const val STAR_LA = "C3 E3 G3 E3 F3 C3 E3 C3 D3 G3 C3 A2 F2 G2 C3/2"
private const val STAR_LB = "E3 C3 D3 B2 C3 A2 G2/2"

// Vivaldi, As Quatro Estações, La primavera, tema de abertura
private const val SPRING_A = "G#5/0.5 G#5/0.5 G#5/0.5 F#5/0.25 E5/0.25 B5/1.5 B5/0.25 A5/0.25"
private const val SPRING = "$SPRING_A $SPRING_A G#5/0.5 A5/0.25 B5/0.25 A5/0.5 G#5/0.5 F#5/1.5"
private const val SPRING_L = "E3 B3 E3 B3 E3 B3 E3 B3 E3 A2 B2/1.5"
private const val SPRING_B = "B5/0.5 A5/0.25 G#5/0.25 A5/0.5 B5/0.5 C#6 B5/0.5 E5/0.5"
private const val SPRING_C = "C#6/0.5 B5/0.5 A5/0.5 G#5/0.5 F#5/1.5"
private const val SPRING_LB = "E3/0.5 E3/0.5 F#3/0.5 G#3/0.5 A3 E3"
private const val SPRING_LC = "A2/0.5 E3/0.5 F#3/0.5 G#3/0.5 B2/1.5"

private const val ODE_L =
    "C3+E3+G3/4 B2+D3+G3/4 C3+E3+G3/4 G2+D3/4 C3+E3+G3/4 B2+D3+G3/4 C3+E3+G3/4 G2+B2/2 C3+E3/2 " +
        "G2+B2/2 C3+E3/2 G2+B2/2 C3+E3/2 G2+B2/2 A2+C3/2 D3+F#3/2 G2+B2/2 C3+E3+G3/4 B2+D3+G3/4 C3+E3+G3/4 G2+B2/2 C3+E3/2"

val SONGS: List<Song> = listOf(
    Song("ode", "Ode à Alegria", "Ludwig van Beethoven", "Beethoven", Level.BEGINNER, 100.0,
        simple = written(100.0, ODE), complete = written(100.0, ODE, ODE_L)),
    Song("surpresa", "Sinfonia Surpresa", "Joseph Haydn", "Haydn", Level.BEGINNER, 76.0, 2.0,
        simple = written(76.0, "$HAYDN_1 $HAYDN_2", bar = 2.0),
        complete = written(76.0, "$HAYDN_1 $HAYDN_2 $HAYDN_1 $HAYDN_2", "$HAYDN_L1 $HAYDN_L2 $HAYDN_L1 $HAYDN_L2", 2.0)),
    Song("largo", "Largo, Novo Mundo", "Antonín Dvořák", "Dvořák", Level.BEGINNER, 60.0,
        simple = written(60.0, "$LARGO_A $LARGO_B"),
        complete = written(60.0, "$LARGO_A $LARGO_B $LARGO_C $LARGO_C $LARGO_A $LARGO_B", "$LARGO_LA $LARGO_LB $LARGO_LC $LARGO_LC $LARGO_LA $LARGO_LB")),
    Song("estrelinha", "Brilha, Brilha, Estrelinha", "Tema usado por Mozart", "Tema usado por Mozart", Level.BEGINNER, 100.0,
        simple = written(100.0, "$STAR_A $STAR_B $STAR_B $STAR_A"),
        complete = written(100.0, "$STAR_A $STAR_B $STAR_B $STAR_A", "$STAR_LA $STAR_LB $STAR_LB $STAR_LA")),
    Song("ninar", "Canção de Ninar", "Johannes Brahms", "Brahms", Level.BEGINNER, 76.0, 3.0, pickup = 1.0, file = "ninar", skip = 5.4),
    Song("minueto", "Minueto em Sol", "Christian Petzold", "Petzold", Level.MEDIUM, 120.0, 3.0, file = "minueto_sol", bassEvery = 3.0, simpleBeats = 96.0),
    Song("elisa", "Para Elisa", "Ludwig van Beethoven", "Beethoven", Level.MEDIUM, 72.0, 1.5, pickup = 0.5, file = "para_elisa", bassEvery = 1.5, simpleBeats = 59.0),
    Song("primavera", "A Primavera", "Antonio Vivaldi", "Vivaldi", Level.MEDIUM, 96.0, pickup = 0.5,
        simple = written(96.0, "E5/0.5 $SPRING", "r/0.5 E3/4 E3/4 E3 A2 B2/1.5", pickup = 0.5),
        complete = written(96.0,
            "E5/0.5 $SPRING E5/0.5 $SPRING E5/0.5 $SPRING_B $SPRING_B $SPRING_C E5/0.5 $SPRING_B $SPRING_B $SPRING_C G#5/0.5 E5/4",
            "r/0.5 $SPRING_L r/0.5 $SPRING_L r/0.5 $SPRING_LB $SPRING_LB $SPRING_LC r/0.5 $SPRING_LB $SPRING_LB $SPRING_LC B2/0.5 E3+B3/4", pickup = 0.5)),
    Song("canone", "Cânone em Ré", "Johann Pachelbel", "Pachelbel", Level.MEDIUM, 54.0, file = "canone", bassEvery = 1.0, simpleBeats = 48.0),
    Song("preludio_do", "Prelúdio em Dó", "Johann Sebastian Bach", "Bach", Level.MEDIUM, 66.0, file = "preludio_do", bassEvery = 2.0),
    Song("luar", "Sonata ao Luar", "Ludwig van Beethoven", "Beethoven", Level.ADVANCED, 54.0, file = "sonata_luar", bassEvery = 4.0),
    Song("noturno", "Noturno op. 9 nº 2", "Frédéric Chopin", "Chopin", Level.ADVANCED, 66.0, 6.0, pickup = 0.5, file = "noturno", bassEvery = 1.5),
    Song("gymnopedie", "Gymnopédie nº 1", "Erik Satie", "Satie", Level.ADVANCED, 72.0, 3.0, file = "gymnopedie", bassEvery = 3.0),
    Song("clair", "Clair de Lune", "Claude Debussy", "Debussy", Level.ADVANCED, 66.0, 4.5, file = "clair", bassEvery = 4.5),
    Song("turca", "Marcha Turca", "Wolfgang Amadeus Mozart", "Mozart", Level.ADVANCED, 126.0, 2.0, pickup = 1.0, file = "marcha_turca", bassEvery = 1.0),
    Song("preludio_mi", "Prelúdio em Mi menor", "Frédéric Chopin", "Chopin", Level.ADVANCED, 60.0, pickup = 1.0, file = "preludio_mi", bassEvery = 4.0),
)

/** Trilha de Expedition 33: as notas entram quando a pessoa adiciona a partitura (MIDI) ou a gravação. */
val EXPEDITION = listOf("Lumière", "Alicia", "Gustave", "Une vie à rêver")
const val EXPEDITION_COMPOSER = "Lorien Testard"

/** Lições que são músicas inteiras do catálogo. */
val PIECE_LESSONS = listOf("preludio_do" to "Prelúdio em Dó, Bach", "preludio_mi" to "Prelúdio em Mi menor, Chopin")

fun versionText(level: Level, complete: Boolean) = when {
    level == Level.BEGINNER && !complete -> "Iniciante. Uma mão, cinco dedos ou quase."
    level == Level.BEGINNER -> "Médio. Duas mãos, com acordes."
    level == Level.MEDIUM && !complete -> "Médio. Melodia com baixo simples."
    !complete -> "Médio a avançado. Menos notas."
    else -> "Avançado. Peça inteira, para piano."
}
