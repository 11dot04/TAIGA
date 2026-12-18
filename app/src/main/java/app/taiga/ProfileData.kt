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

/**
 * Titles from seasons the group has ended in the app, added to the built-in history. [earned] maps a game
 * (an index into GAME_NAMES) to the season labels won, so the cabinet follows what is logged.
 */
fun withEarned(base: List<Shelf>, earned: Map<Int, List<String>>): List<Shelf> {
    val out = base.toMutableList()
    earned.forEach { (g, seasons) ->
        val i = out.indexOfFirst { it.game == GAME_NAMES[g] }
        if (i >= 0) out[i] = out[i].copy(seasons = out[i].seasons + seasons) else out.add(Shelf(GAME_NAMES[g], CUP_OF[g], seasons))
    }
    return out
}

private val NUMBER_WORDS = listOf("No", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten")

/** "Five titles, three games" once someone has won in more than one game; the hand-written line stands otherwise. */
fun cabinetTitle(base: String, shelves: List<Shelf>): String {
    val titles = shelves.sumOf { it.seasons.size }
    if (shelves.size < 2 || titles > 10) return base
    return NUMBER_WORDS[titles] + (if (titles == 1) " title, " else " titles, ") + NUMBER_WORDS[shelves.size].lowercase() + " games"
}

val PROFILES = mapOf(
    "ARYR" to Profile(
        "Five titles, three games", "Aryan Raj", Color(0xFFF3F3EF),
        shelves(0 to listOf("S2", "S4", "S5"), 1 to listOf("S1"), 2 to listOf("S1")),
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
