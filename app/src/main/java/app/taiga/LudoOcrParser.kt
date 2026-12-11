package app.taiga

import android.content.Context
import com.google.mlkit.vision.text.Text

data class LudoScanResult(
    val order: List<String>,
    val events: List<MatchEvent>,
    val summary: String,
)

object LudoOcrParser {
    private val RESULT_KEYWORDS = listOf(
        "winner", "congratulations", "play again", "1st", "2nd", "3rd", "4th",
    )

    fun parse(ctx: Context, visionText: Text): LudoScanResult? {
        val full = visionText.text.lowercase()
        val isResultsScreen = RESULT_KEYWORDS.count { full.contains(it) } >= 2 ||
            (full.contains("win") && (full.contains("play again") || full.contains("lobby") || full.contains("2nd")))

        if (!isResultsScreen) return null

        // Sort all lines top-to-bottom, left-to-right
        val lines = visionText.textBlocks
            .flatMap { it.lines }
            .sortedWith(compareBy({ it.boundingBox?.top ?: 0 }, { it.boundingBox?.left ?: 0 }))

        val ordered = mutableListOf<String>()
        for (line in lines) {
            val resolved = AliasStore.resolvePlayer(ctx, "ludo_king", line.text)
            if (resolved != null && resolved !in ordered) {
                ordered.add(resolved)
            }
        }

        // three finishers fix the fourth; fewer than that and the order would be guesswork
        if (ordered.size < STAND.size - 1) return null

        val fullOrder = ordered + STAND.filter { it !in ordered }
        val events = mutableListOf(
            MatchEvent(
                id = "${System.currentTimeMillis()}_win",
                kind = "Win",
                who = fullOrder.first(),
                note = "Auto-detected from Ludo King",
            ),
        )
        return LudoScanResult(
            order = fullOrder,
            events = events,
            summary = "1.${fullOrder[0]} 2.${fullOrder[1]} 3.${fullOrder[2]} 4.${fullOrder[3]}",
        )
    }
}
