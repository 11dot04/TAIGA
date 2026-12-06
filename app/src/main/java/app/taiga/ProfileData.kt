package app.taiga

import androidx.compose.ui.graphics.Color

/** One trophy shelf: [cup] indexes Art.cups; [seasons] are the titles won (empty = still to win). */
data class Shelf(val game: String, val cup: Int, val seasons: List<String>)

data class PenInfo(val brand: String, val model: String, val note: String, val others: List<Pair<String, String>>)

data class Profile(
    val title: String,
    val handle: String,
    val hero: Color,
    val shelves: List<Shelf>,
    val pen: PenInfo,
    val ludoPoints: Int,
    val poolFrames: Int,
)

// Games in the order used below: 0 Pen-Fighting League, 1 Ludo, 2 Digit War, 3 Hand Cricket, 4 Cutthroat Pool
private val GAME_NAMES = listOf("Pen-Fighting League", "Ludo", "Digit War", "Hand Cricket", "Cutthroat Pool")
private val CUP_OF = intArrayOf(7, 0, 9, 8, 1) // index into the ten trophy outlines

/** Only the titles actually won; everyone has at least one. */
private fun shelves(vararg won: Pair<Int, List<String>>): List<Shelf> =
    won.map { (g, seasons) -> Shelf(GAME_NAMES[g], CUP_OF[g], seasons) }

val PROFILES = mapOf(
    "ARYR" to Profile(
        "Six titles, four games", "Aryan Raj", Color(0xFFF3F3EF),
        shelves(0 to listOf("S2", "S4", "S5"), 1 to listOf("S01"), 2 to listOf("S1"), 4 to listOf("30 Nov")),
        PenInfo(
            "Rorito", "FantaFlo",
            "Three league titles. Sold as LiquiFlo when he first played with it, and as FantaFlo now.",
            listOf("Win" to "spun in defence", "Luxor" to "a clicker, for the feel of steel", "Writometer" to "steady on the spin"),
        ),
        28, 39,
    ),
    "NIKK" to Profile(
        "Three titles, all pen-fighting", "Nikhil Thakur", Color(0xFFFF3D00),
        shelves(0 to listOf("S1", "S3", "S6")),
        PenInfo("The", "Parker", "The finals pen. He lost one without it, and won the next with it.",
            listOf("Agni Amest" to "the thin one that sent a Trimax off the table")),
        27, 23,
    ),
    "ARYK" to Profile(
        "Hand Cricket, S1 and S2", "aryan17", Color(0xFFFF3D00),
        shelves(3 to listOf("S1", "S2")),
        PenInfo("Reynolds", "Trimax", "The heaviest pen in the league, and very hard to shift.",
            listOf("Writometer" to "steady on the spin")),
        27, 17,
    ),
    "AYUR" to Profile(
        "Hand Cricket, S2", "ErrantMood759", Color(0xFFCFCFC9),
        shelves(3 to listOf("S2")),
        PenInfo("Cello", "Butterflow", "Light and smooth. The speed has to come from the hand.", emptyList()),
        23, 0,
    ),
)
