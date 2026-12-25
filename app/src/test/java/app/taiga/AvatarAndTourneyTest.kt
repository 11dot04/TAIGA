package app.taiga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarAndTourneyTest {

    @Test
    fun adjustPixelsNeutralReturnsInputUnchanged() {
        val src = intArrayOf(0xFF000000.toInt(), 0xFF808080.toInt(), 0xFFFFFFFF.toInt())
        val out = PhotoStyles.adjustPixels(src, brightness = 0f, contrast = 1f, threshold = 0.5f)
        assertTrue(src.contentEquals(out))
    }

    @Test
    fun adjustPixelsLiftsDarkPhotoWithLowerThresholdAndHigherBrightness() {
        val dark = intArrayOf(0xFF404040.toInt()) // ~0.25 luminance
        val lifted = PhotoStyles.adjustPixels(dark, brightness = 0.1f, contrast = 1.0f, threshold = 0.25f)
        val darkened = PhotoStyles.adjustPixels(dark, brightness = -0.1f, contrast = 1.0f, threshold = 0.75f)
        val origR = (dark[0] shr 16) and 255
        val liftR = (lifted[0] shr 16) and 255
        val darkR = (darkened[0] shr 16) and 255
        assertTrue("Expected lifted ($liftR) > original ($origR)", liftR > origR)
        assertTrue("Expected darkened ($darkR) < original ($origR)", darkR < origR)
        assertEquals(0xFF, (lifted[0] ushr 24) and 255)
    }

    @Test
    fun completedChampionEnforcesStatusAndMajorityRule() {
        val unfinished = mapOf<String, Any?>("status" to "league", "players" to listOf("ARYR", "ARYK", "NIKK"), "champion" to "ARYR")
        assertNull(Tourney.completedChampion(unfinished))

        val tooSmall = mapOf<String, Any?>("status" to "done", "players" to listOf("ARYR", "ARYK"), "champion" to "ARYR")
        assertNull(Tourney.completedChampion(tooSmall))

        val valid3P = mapOf<String, Any?>("status" to "done", "players" to listOf("ARYR", "ARYK", "NIKK"), "champion" to "NIKK")
        assertEquals("NIKK", Tourney.completedChampion(valid3P))
    }

    @Test
    fun liveGamesAggregatesCompletedHandToursIntoHandcRow() {
        val base = GAMES.first { it.key == "handc" }
        val tours = listOf(
            "200" to mapOf<String, Any?>("status" to "done", "at" to 200L, "players" to listOf("ARYR", "ARYK", "NIKK"), "champion" to "ARYR"),
            "100" to mapOf<String, Any?>("status" to "done", "at" to 100L, "players" to ORDER, "champion" to "ARYK"),
            "300" to mapOf<String, Any?>("status" to "done", "at" to 300L, "players" to listOf("ARYR", "AYUR"), "champion" to "AYUR"),
            "400" to mapOf<String, Any?>("status" to "playoff", "at" to 400L, "players" to ORDER, "champion" to "NIKK"),
        )
        val merged = liveGames(emptyList(), tours).first { it.key == "handc" }
        assertEquals(base.total + 2, merged.total)
        assertEquals((base.v["ARYR"] ?: 0) + 1, merged.v["ARYR"])
        assertEquals((base.v["ARYK"] ?: 0) + 1, merged.v["ARYK"])
        assertEquals(base.v["AYUR"] ?: 0, merged.v["AYUR"])
        assertEquals(base.v["NIKK"] ?: 0, merged.v["NIKK"])
    }

    @Test
    fun handTourSeasonsOrdersOldestFirstAndNumbersAfterBuiltIn() {
        val baseTotal = GAMES.first { it.key == "handc" }.total
        val tours = listOf(
            "200" to mapOf<String, Any?>("status" to "done", "at" to 200L, "players" to listOf("ARYR", "ARYK", "NIKK"), "champion" to "ARYR"),
            "100" to mapOf<String, Any?>("status" to "done", "at" to 100L, "players" to ORDER, "champion" to "NIKK"),
        )
        val seasons = handTourSeasons(tours)
        assertEquals(2, seasons.size)
        assertEquals(baseTotal + 1, seasons[0].n)
        assertEquals(listOf("NIKK"), championsOf(seasons[0]))
        assertEquals(baseTotal + 2, seasons[1].n)
        assertEquals(listOf("ARYR"), championsOf(seasons[1]))
        assertTrue(seasons.all { it.closed })
    }

    @Test
    fun liveGamesAggregatesCompletedDotsBoxesWithMajorityRule() {
        val base = GAMES.first { it.key == "dots" }
        val g3p = DbGame(
            id = "d1",
            players = listOf("ARYR", "ARYK", "NIKK"),
            turn = 0,
            h = emptyList(),
            v = emptyList(),
            boxes = listOf("ARYR", "ARYR", "ARYK", "NIKK"),
            status = "done",
            updatedAt = 100L,
            size = 4,
        )
        val g2p = g3p.copy(id = "d2", players = listOf("ARYR", "ARYK"), boxes = listOf("ARYK", "ARYK"))
        val gActive = g3p.copy(id = "d3", status = "active")
        val merged = liveGames(emptyList(), emptyList(), listOf(g3p, g2p, gActive)).first { it.key == "dots" }
        assertEquals(base.total + 1, merged.total)
        assertEquals((base.v["ARYR"] ?: 0) + 1, merged.v["ARYR"])
        assertEquals(base.v["ARYK"] ?: 0, merged.v["ARYK"])
        assertEquals(base.v["NIKK"] ?: 0, merged.v["NIKK"])
    }
}
