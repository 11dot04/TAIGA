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
    val coverage = parseFrames(m.notes).first
    line(
        "COVERAGE: " + when {
            coverage.isNotEmpty() -> "frame-by-frame tables for ${coverage.size} frames" + if (m.events.isNotEmpty()) " and ${m.events.size} events" else ""
            m.events.isNotEmpty() -> "${m.events.size} events but no frame tables"
            else -> "final scores only; keep the piece very short and do not describe frames that are not listed"
        },
    )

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
        narrativeFacts(cards, m.events) { line(it) }
    }

    if (m.events.isNotEmpty()) {
        line()
        line("EVENTS (counted across the whole session; never attach these to one moment):")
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

/** How the session unfolded: the running score, the biggest lead, who got hunted, who came back. All counted here. */
private fun narrativeFacts(cards: List<FrameCard>, events: List<MatchEvent>, out: (String) -> Unit) {
    val ordered = cards.sortedBy { it.n }
    val names = ordered.flatMap { c -> c.rows.map { it.name } }.filter { !it.endsWith("(bot)") }.distinct()
    if (names.size < 2 || ordered.size < 2) return

    val tally = names.associateWith { 0 }.toMutableMap()
    val before = mutableMapOf<Int, Map<String, Int>>()
    val after = mutableMapOf<Int, Map<String, Int>>()
    val leads = mutableListOf<Triple<Int, String?, Int>>()
    ordered.forEach { c ->
        before[c.n] = tally.toMap()
        c.rows.firstOrNull { it.place == 1 }?.name?.let { w -> if (w in tally) tally[w] = (tally[w] ?: 0) + 1 }
        after[c.n] = tally.toMap()
        val sorted = tally.entries.sortedByDescending { it.value }
        val margin = sorted[0].value - sorted[1].value
        leads.add(Triple(c.n, if (margin > 0) sorted[0].key else null, margin))
    }

    out("- Running frame score (frames won so far):")
    ordered.forEach { c ->
        out("  After Frame ${c.n}: " + after.getValue(c.n).entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${it.value}" })
    }
    fun winsIn(list: List<FrameCard>): String {
        val w = names.associateWith { 0 }.toMutableMap()
        list.forEach { c -> c.rows.firstOrNull { it.place == 1 }?.name?.let { n -> if (n in w) w[n] = (w[n] ?: 0) + 1 } }
        return w.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${it.value}" }
    }
    if (ordered.size >= 6) {
        val chunk = (ordered.size + 2) / 3
        out("- Frames won by stretch: " + ordered.chunked(chunk).joinToString(" | ") { ch -> "Frames ${ch.first().n}-${ch.last().n}: ${winsIn(ch)}" })
    }
    if (ordered.size >= 8) {
        val tail = ordered.takeLast(5)
        out("- Final five frames (Frames ${tail.first().n}-${tail.last().n}): ${winsIn(tail)}")
    }
    val big = leads.maxByOrNull { it.third }
    if (big != null && big.third >= 2 && big.second != null) {
        val score = after.getValue(big.first).entries.sortedByDescending { it.value }.joinToString("-") { "${it.value}" }
        out("- Largest lead: ${big.second} by ${big.third} frames after Frame ${big.first} (frame score $score)")
        leads.filter { it.first > big.first }.minByOrNull { it.third }?.let {
            if (it.third < big.third) out("- That lead was later cut to ${it.third} after Frame ${it.first}")
        }
    }
    val soleLeaders = leads.mapNotNull { it.second }
    val changes = soleLeaders.zipWithNext().count { (a, b) -> a != b }
    out("- Times the sole leader changed: $changes")

    val lastPlace = ordered.mapNotNull { c -> c.rows.maxByOrNull { it.place }?.takeIf { it.place >= 2 }?.name }
        .filter { !it.endsWith("(bot)") }.groupingBy { it }.eachCount()
    if (lastPlace.isNotEmpty()) {
        out("- Knocked out first (placed last) most often: " + lastPlace.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} in ${it.value} of ${ordered.size} frames" })
    }

    val tagged = events.filter { it.frame > 0 }
    if (tagged.isEmpty()) return

    val wonAfterOut = ordered.filter { c ->
        val w = c.rows.firstOrNull { it.place == 1 }?.name ?: return@filter false
        val knocked = tagged.filter { it.frame == c.n && it.kind == "Elimination" && it.who == w }
        val back = tagged.filter { it.frame == c.n && it.kind == "Comeback" && it.who == w }
        knocked.isNotEmpty() && back.any { b -> knocked.any { it.at <= b.at } }
    }
    if (wonAfterOut.isNotEmpty()) {
        out("- Won a frame after being knocked out earlier in it and brought back by a foul: " +
            wonAfterOut.joinToString(", ") { c -> "${c.rows.first { it.place == 1 }.name} in Frame ${c.n}" })
    }

    // while one player led by two or more frames, what did the other two do with their pots?
    val ledBy = mutableMapOf<String, MutableList<Int>>()
    ordered.forEach { c ->
        val s = before.getValue(c.n).entries.sortedByDescending { it.value }
        if (s.size >= 2 && s[0].value - s[1].value >= 2) ledBy.getOrPut(s[0].key) { mutableListOf() }.add(c.n)
    }
    val top = ledBy.entries.maxByOrNull { it.value.size }
    if (top != null && top.value.size >= 2) {
        val leader = top.key
        val frames = top.value.toSet()
        val pots = tagged.filter { it.kind == "Pot" && it.frame in frames && it.target.isNotBlank() }
        val onLeader = pots.count { it.target == leader && it.who != leader }
        val byLeader = pots.count { it.who == leader && it.target != leader }
        val among = pots.count { it.who != leader && it.target != leader && it.who != it.target }
        out("- While $leader led by two or more frames (${frames.size} frames, Frame ${frames.min()} to Frame ${frames.max()}): the others potted $leader's balls $onLeader times, $leader potted theirs $byLeader times, and the others potted each other's balls $among times")
    }
}
