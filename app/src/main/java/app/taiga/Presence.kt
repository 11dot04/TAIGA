package app.taiga

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay

/**
 * Who is actually in a live room. Everybody with a room open writes a heartbeat every half minute. A waiting
 * room with no heartbeat for a minute and a half is treated as closed, and so is one everybody has backed out of,
 * so nobody joins a room whose host has already left. Used by hand cricket and Ludo alike.
 */
object RoomPresence {
    private const val LOBBY_MS = 90_000L
    private const val PLAY_MS = 10 * 60_000L
    const val BEAT_MS = 30_000L

    /** Whether a room should still be offered to people. Rooms from before heartbeats fall back to when they opened. */
    fun alive(m: Map<String, Any?>, now: Long): Boolean {
        val status = m["status"] as? String ?: ""
        if (status == "done" || status == "closed") return false
        val seen = (m["seen"] as? Map<*, *>)?.values?.mapNotNull { (it as? Number)?.toLong() }?.maxOrNull()
            ?: (m["at"] as? Number)?.toLong() ?: 0L
        return now - seen < if (status == "lobby") LOBBY_MS else PLAY_MS
    }

    private fun ref(coll: String, id: String) = FirebaseFirestore.getInstance().collection(coll).document(id)

    fun beat(coll: String, id: String, who: String) {
        runCatching { ref(coll, id).update("seen.$who", System.currentTimeMillis()) }
    }

    /** Backing out of a waiting room takes you off its list; the last one out closes it. */
    fun leave(coll: String, id: String, who: String) {
        val r = ref(coll, id)
        runCatching {
            FirebaseFirestore.getInstance().runTransaction<Boolean> { tx ->
                val cur = tx.get(r).data ?: return@runTransaction false
                if (cur["status"] != "lobby" || cur["tour"] == true) return@runTransaction false   // a tournament game's room is never closed by backing out
                val left = (cur["joined"] as? List<*>)?.map { it.toString() }.orEmpty() - who
                val up = mutableMapOf<String, Any>("joined" to left)
                if (left.isEmpty()) up["status"] = "closed"
                tx.update(r, up)
                true
            }
        }
    }

    fun fresh(host: String): Map<String, Long> = mapOf(host to System.currentTimeMillis())
}

/** The clock for lists of rooms, so one that goes quiet drops off without waiting for the next change. */
@Composable
fun rememberRoomClock(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    return now
}

/** Keeps a heartbeat going while a room is open, and leaves the waiting list when it is closed. */
@Composable
fun RoomHeartbeat(coll: String, id: String, who: String) {
    LaunchedEffect(id) { while (true) { RoomPresence.beat(coll, id, who); delay(RoomPresence.BEAT_MS) } }
    androidx.compose.runtime.DisposableEffect(id) { onDispose { RoomPresence.leave(coll, id, who) } }
}
