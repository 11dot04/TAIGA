package app.taiga

private val FULL_NAMES = mapOf("ARYR" to "Aryan Raj", "ARYK" to "Aryan Ojha", "NIKK" to "Nikhil Kumar", "AYUR" to "Ayush Raj")

/**
 * Everything the story writer is allowed to know about one logged match, as plain text.
 * All the arithmetic happens here, in code, so the writer only has to quote numbers, never work them out.
 */
fun storyFacts(m: LoggedMatch): String {
    val meta = GAME_META[m.game]
    val sb = StringBuilder()
    fun line(s: String = "") { sb.append(s).append('\n') }

    line("GAME: ${meta?.name ?: m.game}" + if (m.source == "bloob.io") " (played on bloob.io)" else "")
    line("DATE: ${m.date}")
    if (m.title.isNotBlank()) line("SESSION TITLE: ${m.title}")
    if (m.title.contains("vs bot", ignoreCase = true)) line("NOTE: this was practice against a computer opponent")
    line("LOGGED BY: ${m.by}")

    val players = (m.scores.keys + m.events.flatMap { listOf(it.who, it.target) } + m.order).filter { it.isNotBlank() && it in FULL_NAMES }.distinct()
    if (players.isNotEmpty()) line("PLAYERS: " + players.joinToString(", ") { "$it (${FULL_NAMES[it]})" })

    if (m.scores.isNotEmpty()) {
        val unit = meta?.unitLabel ?: "points"
        line("RESULT (${unit.lowercase()}): " + m.scores.entries.sortedByDescending { it.value }.joinToString(" · ") { "${it.key} ${it.value}" })
    }
    if (m.order.isNotEmpty()) line("FINISHING ORDER: " + m.order.mapIndexed { i, p -> "${i + 1}. $p" }.joinToString(" · "))
    if (m.winner.isNotBlank()) line("WINNER: ${m.winner}")
    if (m.margin.isNotBlank()) line("MARGIN: ${m.margin}")

    val (cards, rest) = parseFrames(m.notes)
    if (cards.isNotEmpty()) {
        line()
        line("FRAMES: ${cards.size}")
        cards.forEach { c ->
            line("Frame ${c.n}: " + c.rows.joinToString(" | ") { r ->
                val acc = if (r.shots > 0) " (${r.pots * 100 / r.shots}% of shots potted)" else ""
                "#${r.place} ${r.name}: ${r.shots} shots, ${r.pots} pots, ${r.fouls} fouls$acc"
            })
        }
        val allRows = cards.flatMap { c -> c.rows.map { c.n to it } }.filter { !it.second.name.endsWith("(bot)") }
        line()
        line("DERIVED FACTS (already worked out, safe to quote):")
        val wins = cards.mapNotNull { c -> c.rows.firstOrNull { it.place == 1 }?.name }.groupingBy { it }.eachCount()
        if (wins.isNotEmpty()) line("- Frames won: " + wins.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${it.value}" })
        allRows.maxByOrNull { it.second.pots }?.let { (n, r) -> if (r.pots > 0) line("- Most pots in one frame: ${r.name} with ${r.pots} (Frame $n)") }
        allRows.filter { it.second.shots >= 4 }.maxByOrNull { it.second.pots.toDouble() / it.second.shots }?.let { (n, r) ->
            line("- Sharpest frame (4+ shots): ${r.name} in Frame $n, ${r.pots} pots from ${r.shots} shots")
        }
        allRows.maxByOrNull { it.second.fouls }?.let { (n, r) -> if (r.fouls > 0) line("- Most fouls in one frame: ${r.name} with ${r.fouls} (Frame $n)") }
        val totals = allRows.groupBy { it.second.name }.mapValues { (_, v) -> Triple(v.sumOf { it.second.shots }, v.sumOf { it.second.pots }, v.sumOf { it.second.fouls }) }
        line("- Session totals (shots, pots, fouls): " + totals.entries.joinToString(" · ") { "${it.key} ${it.value.first}/${it.value.second}/${it.value.third}" })
        totals.entries.filter { it.value.first >= 10 }.maxByOrNull { it.value.second.toDouble() / it.value.first }?.let {
            line("- Best session accuracy: ${it.key}, ${it.value.second * 100 / it.value.first}% (${it.value.second} pots from ${it.value.first} shots)")
        }
    }

    if (m.events.isNotEmpty()) {
        line()
        line("EVENTS (counted):")
        val pots = m.events.filter { it.kind == "Pot" }.groupBy { it.who to it.target }.entries.sortedByDescending { it.value.size }
        if (pots.isNotEmpty()) line("- Pots, shooter to owner of the ball: " + pots.joinToString("; ") { "${it.key.first}" + (if (it.key.second.isNotBlank()) " to ${it.key.second}" else "") + " x${it.value.size}" })
        val fouls = m.events.filter { it.kind == "Foul" }.groupBy { it.who }
        if (fouls.isNotEmpty()) line("- Fouls: " + fouls.entries.sortedByDescending { it.value.size }.joinToString("; ") { (who, l) ->
            "$who x${l.size}" + l.map { it.note }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.joinToString(", ", " (", ")") { "${it.key} x${it.value}" }.let { if (it == " ()") "" else it }
        })
        val out = m.events.filter { it.kind == "Elimination" }.groupingBy { it.who }.eachCount()
        val back = m.events.filter { it.kind == "Comeback" }.groupingBy { it.who }.eachCount()
        if (out.isNotEmpty() || back.isNotEmpty()) {
            line("- Eliminations and comebacks (a comeback is a foul bringing a knocked-out player back): " +
                (out.keys + back.keys).distinct().joinToString("; ") { "$it out x${out[it] ?: 0}, back x${back[it] ?: 0}" })
        }
        val other = m.events.filter { it.kind !in setOf("Pot", "Foul", "Elimination", "Comeback") }.groupBy { it.kind }
        other.forEach { (k, l) -> line("- $k: " + l.joinToString("; ") { e -> e.who + (if (e.target.isNotBlank()) " to ${e.target}" else "") + (if (e.note.isNotBlank()) " (${e.note})" else "") }) }
    }
    if (rest.isNotEmpty()) {
        line()
        line("LOGGER'S OWN NOTES: " + rest.joinToString(" "))
    }
    return sb.toString().trim()
}
