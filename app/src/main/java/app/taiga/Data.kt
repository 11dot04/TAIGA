package app.taiga

val PLAYERS = listOf("AYUR", "NIKK", "ARYK", "ARYR")

/** What is listed above a name when its silhouette is tapped. */
val ACHIEVEMENTS = mapOf(
    "AYUR" to listOf("HC"),
    "NIKK" to listOf("PFL 3x", "RC"),
    "ARYK" to listOf("HC"),
    "ARYR" to listOf("PFL 3x", "LUDO", "DW", "CP"),
)

sealed interface Page {
    data class Title(val kicker: String, val title: String, val line: String) : Page
    data class Tally(val kicker: String, val title: String, val rows: List<Pair<String, Int>>, val note: String) : Page
    data class Note(val kicker: String, val title: String, val body: String) : Page
}

data class Story(val id: String, val day: String, val month: String, val caption: String, val pages: List<Page>)

val STORIES = listOf(
    Story(
        "nov29", "29", "NOV", "Four games, one night",
        listOf(
            Page.Title("29 November", "Four games,\none night", "Cutthroat Pool, Ludo, Among Us and F1."),
            Page.Tally("Cutthroat Pool · Session one", "Level at the top", listOf("ARYR" to 2, "NIKK" to 2, "ARYK" to 1, "AYUR" to 0), "Frames won, before Ludo Matchday 15."),
            Page.Note("Ludo · Matchday 15", "NIKK wins the day,\nARYR the title", "NIKK finished his last two tokens on back-to-back moves for a fifth win, having made up 41 squares. ARYR rolled the number he needed on the next turn and took the title by a single point.\n\n“I won? Two tokens to one.”  NIKK\n“I won.”  ARYR"),
            Page.Tally("Cutthroat Pool · Session two", "NIKK pulls clear", listOf("NIKK" to 7, "ARYR" to 5, "ARYK" to 3), "AYUR sat this one out."),
            Page.Note("Among Us", "One win each\nas impostor", "Each of the four won a game as the impostor. The rest of the night was not recorded."),
            Page.Tally("F1 · To finish", "ARYK, by one", listOf("ARYK" to 5, "ARYR" to 4, "NIKK" to 0), "ARYK won the last race, and the night, five to four."),
        ),
    ),
    Story(
        "nov30", "30", "NOV", "Fifteen frames of pool",
        listOf(
            Page.Title("30 November", "Fifteen frames\nof pool", "22:30 to 00:30. The last day of the series."),
            Page.Tally("Cutthroat Pool · Last day", "NIKK takes the day", listOf("NIKK" to 7, "ARYR" to 6, "ARYK" to 2), "NIKK won seven frames, one more than ARYR. ARYR still took the series, 39 frames to 23."),
        ),
    ),
)

data class Quote(val parts: List<Pair<String, Boolean>>, val who: String, val context: String)

val QUOTES = listOf(
    Quote(
        listOf("“Sala phone me " to false, "top 5" to true, " per " to false, "5 group" to true, " hi hai sala.”" to false),
        "NIKK", "On the groups, after TAIGA 3.0 became The Tribe and then TAIGA 4.0",
    ),
    Quote(
        listOf("“Kisi film ka " to false, "writer" to true, " bana do … end me woh " to false, "flim" to true, " porn film hi hogi.”" to false),
        "ARYK", "From the group chat",
    ),
    Quote(
        listOf("“Ayush to " to false, "modi" to true, " se v jada " to false, "busy" to true, " h.”" to false),
        "NIKK", "On AYUR sitting out 7 of 8 Cutthroat Pool sessions",
    ),
)
