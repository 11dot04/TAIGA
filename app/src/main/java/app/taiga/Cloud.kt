package app.taiga

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions

/**
 * Shared backend (Firebase). Identity works like this: every phone signs in anonymously, then
 * claims one of the four names with that person's invite code. The Firestore rules check the
 * code (kept in `codes/{name}`, which no client can read) and then only let a phone change its
 * own vote and its own free days.
 */
object Cloud {
    /** False until google-services.json is in the project, so the app still runs on local storage. */
    fun available(ctx: Context): Boolean = FirebaseApp.getApps(ctx).isNotEmpty()

    private val db get() = FirebaseFirestore.getInstance()

    private fun signIn(done: (String?) -> Unit) {
        val a = FirebaseAuth.getInstance()
        val u = a.currentUser
        if (u != null) done(u.uid)
        else a.signInAnonymously().addOnCompleteListener { done(if (it.isSuccessful) it.result?.user?.uid else null) }
    }

    /** The name this phone has already claimed, or null. */
    fun myName(done: (String?) -> Unit) = signIn { uid ->
        if (uid == null) done(null)
        else db.collection("members").document(uid).get()
            .addOnSuccessListener { done(it.getString("name")) }
            .addOnFailureListener { done(null) }
    }

    /** Claims [name] with [code]. Calls back with null on success, otherwise a message. */
    fun claim(name: String, code: String, done: (String?) -> Unit) = signIn { uid ->
        if (uid == null) done("Couldn’t reach the server.")
        else {
            val b = db.batch()
            b.set(db.collection("names").document(name), mapOf("uid" to uid, "code" to code.trim()))
            b.set(db.collection("members").document(uid), mapOf("name" to name))
            b.commit()
                .addOnSuccessListener { done(null) }
                .addOnFailureListener { e ->
                    val denied = (e as? com.google.firebase.firestore.FirebaseFirestoreException)?.code ==
                        com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
                    done(if (denied) "That code doesn’t match $name." else "Couldn’t reach the server. Check your connection and try again.")
                }
        }
    }

    /** Live plans, newest first. Returns a function that stops listening. */
    fun listenPlans(onChange: (List<Plan>) -> Unit): () -> Unit {
        val r = db.collection("plans").orderBy("at", Query.Direction.DESCENDING).addSnapshotListener { s, _ ->
            if (s != null) onChange(
                s.documents.mapNotNull { d ->
                    val id = d.id.toLongOrNull() ?: return@mapNotNull null
                    val votes = (d.get("votes") as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value.toString() } ?: emptyMap()
                    val ph = d.get("photo") as? Map<*, *>
                    val photo = ph?.let { m -> (m["url"] as? String)?.let { PlanPhoto(it, m["by"] as? String ?: "", m["link"] as? String ?: "") } }
                    Plan(id, d.getString("t") ?: "", d.getString("d") ?: "", votes, photo)
                },
            )
        }
        return { r.remove() }
    }

    /** Live free days for everyone: name to set of ISO dates. */
    fun listenFree(onChange: (Map<String, Set<String>>) -> Unit): () -> Unit {
        val r = db.collection("free").addSnapshotListener { s, _ ->
            if (s != null) onChange(
                s.documents.associate { d -> d.id to ((d.get("days") as? List<*>)?.map { it.toString() }?.toSet() ?: emptySet()) },
            )
        }
        return { r.remove() }
    }

    fun addPlan(p: Plan, by: String) {
        db.collection("plans").document(p.id.toString())
            .set(mapOf("t" to p.t, "d" to p.d, "by" to by, "at" to p.id, "votes" to emptyMap<String, String>()))
    }

    fun vote(id: Long, name: String, v: String) {
        db.collection("plans").document(id.toString())
            .update(FieldPath.of("votes", name), if (v.isEmpty()) FieldValue.delete() else v)
    }

    fun removePlan(id: Long) {
        db.collection("plans").document(id.toString()).delete()
    }

    fun setFree(name: String, days: Set<String>) {
        db.collection("free").document(name).set(mapOf("days" to days.sorted()))
    }

    /** Live logged matches, newest first. Returns a function that stops listening. */
    fun listenMatches(onChange: (List<LoggedMatch>) -> Unit): () -> Unit {
        val r = db.collection("matches").orderBy("at", Query.Direction.DESCENDING).addSnapshotListener { s, _ ->
            if (s != null) onChange(
                s.documents.mapNotNull { d ->
                    val id = d.id.toLongOrNull() ?: return@mapNotNull null
                    d.data?.let { matchFrom(id, it) }
                },
            )
        }
        return { r.remove() }
    }

    private fun eventMap(e: MatchEvent) = mapOf(
        "id" to e.id,
        "kind" to e.kind,
        "who" to e.who,
        "target" to e.target,
        "note" to e.note,
        "at" to e.at,
        "frame" to e.frame,
    )

    fun matchFrom(id: Long, d: Map<String, Any?>): LoggedMatch {
        fun text(k: String) = d[k] as? String ?: ""
        val scores = (d["scores"] as? Map<*, *>)?.entries?.associate {
            it.key.toString() to ((it.value as? Number)?.toInt() ?: 0)
        } ?: emptyMap()
        val order = (d["order"] as? List<*>)?.map { it.toString() } ?: emptyList()
        val events = (d["events"] as? List<*>)?.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            MatchEvent(
                id = m["id"]?.toString() ?: "",
                kind = m["kind"]?.toString() ?: "",
                who = m["who"]?.toString() ?: "",
                target = m["target"]?.toString() ?: "",
                note = m["note"]?.toString() ?: "",
                at = (m["at"] as? Number)?.toLong() ?: id,
                frame = (m["frame"] as? Number)?.toInt() ?: 0,
            )
        } ?: emptyList()
        return LoggedMatch(
            id = id,
            game = text("game"),
            title = text("title"),
            date = text("date"),
            whenLabel = text("whenLabel"),
            scores = scores,
            order = order,
            winner = text("winner"),
            margin = text("margin"),
            notes = text("notes"),
            events = events,
            source = d["source"] as? String ?: "manual",
            by = text("by"),
            at = (d["at"] as? Number)?.toLong() ?: id,
        )
    }

    private fun matchMap(m: LoggedMatch): Map<String, Any> = mapOf(
        "game" to m.game,
        "title" to m.title,
        "date" to m.date,
        "whenLabel" to m.whenLabel,
        "scores" to m.scores,
        "order" to m.order,
        "winner" to m.winner,
        "margin" to m.margin,
        "notes" to m.notes,
        "events" to m.events.map(::eventMap),
        "source" to m.source,
        "by" to m.by,
        "at" to m.at,
    )

    fun addMatch(m: LoggedMatch) {
        db.collection("matches").document(m.id.toString()).set(matchMap(m))
    }

    fun appendMatchEvent(matchId: Long, event: MatchEvent) {
        db.collection("matches").document(matchId.toString())
            .update("events", FieldValue.arrayUnion(eventMap(event)))
    }

    // ---- live hand cricket rooms (logic in HandCricket.kt, rule in firestore.rules) ----

    private fun room(id: String) = db.collection("handlive").document(id)

    fun listenRooms(onChange: (List<Pair<String, Map<String, Any?>>>) -> Unit): () -> Unit {
        val r = db.collection("handlive").whereGreaterThan("at", System.currentTimeMillis() - 12L * 3600_000L)
            .addSnapshotListener { s, _ ->
                if (s != null) onChange(s.documents.mapNotNull { d -> d.data?.let { d.id to it } })
            }
        return { r.remove() }
    }

    fun listenRoom(id: String, onChange: (Map<String, Any?>?) -> Unit): () -> Unit {
        val r = room(id).addSnapshotListener { s, _ -> if (s != null) onChange(s.data) }
        return { r.remove() }
    }

    fun createRoom(id: String, data: Map<String, Any>) {
        room(id).set(data)
    }

    /** Reads the room, lets [apply] say what changes, and writes it in one transaction so two throws cannot collide. */
    fun roomUpdate(id: String, apply: (Map<String, Any?>) -> Map<String, Any>?) {
        val ref = room(id)
        db.runTransaction<Boolean> { tx ->
            val cur = tx.get(ref).data ?: return@runTransaction false
            val up = apply(cur) ?: return@runTransaction false
            tx.update(ref, up)
            true
        }
    }

    // ---- places and the daily sheet ----

    fun placeFrom(d: Map<String, Any?>) = Place(
        d["town"] as? String ?: "",
        (d["lat"] as? Number)?.toDouble() ?: 0.0,
        (d["lon"] as? Number)?.toDouble() ?: 0.0,
        d["up"] as? String ?: "",
    )

    fun placesTask() = db.collection("places").get()

    fun listenPlaces(onChange: (Map<String, Place>) -> Unit): () -> Unit {
        val r = db.collection("places").addSnapshotListener { s, _ ->
            if (s != null) onChange(s.documents.mapNotNull { d -> d.data?.let { d.id to placeFrom(it) } }.toMap())
        }
        return { r.remove() }
    }

    fun setPlace(name: String, p: Place) {
        db.collection("places").document(name).set(mapOf("town" to p.town, "lat" to p.lat, "lon" to p.lon, "up" to p.up))
    }

    // ---- photos: one small JPEG per person, and the look they picked for it

    fun listenAvatars(onChange: (Map<String, AvatarDoc>) -> Unit): () -> Unit {
        val r = db.collection("avatars").addSnapshotListener { s, _ ->
            if (s != null) onChange(
                s.documents.mapNotNull { d ->
                    val img = d.getString("img") ?: return@mapNotNull null
                    d.id to AvatarDoc(img, PhotoStyle.of(d.getString("style")), (d.get("at") as? Number)?.toLong() ?: 0L, d.getString("mask"))
                }.toMap(),
            )
        }
        return { r.remove() }
    }

    /** [onDone] gets null when the save went through, or the reason it did not. */
    fun setAvatar(name: String, img: String, mask: String?, style: PhotoStyle, onDone: (String?) -> Unit = {}) {
        val doc = mutableMapOf<String, Any>("img" to img, "style" to style.id, "at" to System.currentTimeMillis())
        if (mask != null) doc["mask"] = mask
        db.collection("avatars").document(name).set(doc).addOnCompleteListener { onDone(if (it.isSuccessful) null else (it.exception?.message ?: "unknown")) }
    }

    /** Add the subject mask to a photo saved without one. */
    fun setAvatarMask(name: String, mask: String, onDone: (String?) -> Unit = {}) {
        db.collection("avatars").document(name).update(mapOf("mask" to mask))
            .addOnCompleteListener { onDone(if (it.isSuccessful) null else (it.exception?.message ?: "unknown")) }
    }

    /** Only the look changes; the photo stays as it is. */
    fun setAvatarStyle(name: String, style: PhotoStyle) {
        db.collection("avatars").document(name).update(mapOf("style" to style.id))
    }

    // ---- signatures: one small text per person (see Signatures.encode)

    fun listenSignatures(onChange: (Map<String, String>) -> Unit): () -> Unit {
        val r = db.collection("signatures").addSnapshotListener { s, _ ->
            if (s != null) onChange(s.documents.mapNotNull { d -> d.getString("data")?.let { d.id to it } }.toMap())
        }
        return { r.remove() }
    }

    fun setSignature(name: String, data: String, onDone: (String?) -> Unit = {}) {
        db.collection("signatures").document(name).set(mapOf("data" to data, "at" to System.currentTimeMillis()))
            .addOnCompleteListener { onDone(if (it.isSuccessful) null else (it.exception?.message ?: "unknown")) }
    }

    fun clearSignature(name: String, onDone: (String?) -> Unit = {}) {
        db.collection("signatures").document(name).delete()
            .addOnCompleteListener { onDone(if (it.isSuccessful) null else (it.exception?.message ?: "unknown")) }
    }

    // ---- themes: each person's Swiss palette and grid preferences ----

    fun themeFrom(d: Map<String, Any?>): ThemeChoice = ThemeChoice(
        preset = d["preset"] as? String ?: ThemePreset.TAIGA.id,
        accent = (d["accent"] as? Number)?.toInt(),
        polarity = d["polarity"] as? String ?: ThemePolarity.SPLIT.id,
        texture = d["texture"] as? String ?: TextureLevel.PRINT.id,
        homeBg = d["homeBg"] as? String ?: HomeBg.CONTOURS.id,
        homeWidgets = d["homeWidgets"] as? Boolean ?: true,
        gridMarks = d["gridMarks"] as? Boolean ?: true,
        reducedMotion = d["reducedMotion"] as? Boolean ?: false,
        at = (d["at"] as? Number)?.toLong() ?: 0L,
    )

    fun listenThemes(onChange: (Map<String, ThemeChoice>) -> Unit): () -> Unit {
        val r = db.collection("themes").addSnapshotListener { s, _ ->
            if (s != null) onChange(s.documents.mapNotNull { d -> d.data?.let { d.id to themeFrom(it) } }.toMap())
        }
        return { r.remove() }
    }

    fun setTheme(name: String, choice: ThemeChoice, onDone: (String?) -> Unit = {}) {
        val doc = mutableMapOf<String, Any>(
            "preset" to choice.preset,
            "polarity" to choice.polarity,
            "texture" to choice.texture,
            "homeBg" to choice.homeBg,
            "homeWidgets" to choice.homeWidgets,
            "gridMarks" to choice.gridMarks,
            "reducedMotion" to choice.reducedMotion,
            "at" to System.currentTimeMillis(),
        )
        if (choice.accent != null) doc["accent"] = choice.accent
        db.collection("themes").document(name).set(doc)
            .addOnCompleteListener { onDone(if (it.isSuccessful) null else (it.exception?.message ?: "unknown")) }
    }

    // ---- status: a short one-line mode per friend shown in the Home Pulse strip ----

    fun listenStatuses(onChange: (Map<String, Pair<String, Long>>) -> Unit): () -> Unit {
        val r = db.collection("status").addSnapshotListener { s, _ ->
            if (s != null) onChange(
                s.documents.mapNotNull { d ->
                    val text = d.getString("text") ?: return@mapNotNull null
                    d.id to (text to ((d.get("at") as? Number)?.toLong() ?: 0L))
                }.toMap(),
            )
        }
        return { r.remove() }
    }

    fun setStatus(name: String, text: String, onDone: (Boolean) -> Unit = {}) {
        db.collection("status").document(name)
            .set(mapOf("text" to text.trim().take(60), "at" to System.currentTimeMillis()))
            .addOnCompleteListener { onDone(it.isSuccessful) }
    }

    /** Where each of us has a finger on the Pour, as a fraction of the screen. */
    fun listenTouch(onChange: (Map<String, Touch>) -> Unit): () -> Unit {
        val r = db.collection("touch").addSnapshotListener { s, _ ->
            if (s != null) onChange(
                s.documents.mapNotNull { d ->
                    val x = (d.get("x") as? Number)?.toFloat() ?: return@mapNotNull null
                    val y = (d.get("y") as? Number)?.toFloat() ?: return@mapNotNull null
                    d.id to Touch(x, y, d.getBoolean("on") == true, (d.get("at") as? Number)?.toLong() ?: 0L)
                }.toMap(),
            )
        }
        return { r.remove() }
    }

    fun setTouch(name: String, x: Float, y: Float, on: Boolean) {
        db.collection("touch").document(name).set(mapOf("x" to x, "y" to y, "on" to on, "at" to System.currentTimeMillis()))
    }

    private fun sheet(day: String) = db.collection("sketch").document(day)

    private fun strokeMap(s: Stroke4) = mapOf("by" to s.by, "p" to s.points, "at" to s.at)

    fun strokesFrom(d: Map<String, Any?>?): List<Stroke4> = (d?.get("s") as? List<*>)?.mapNotNull { raw ->
        val m = raw as? Map<*, *> ?: return@mapNotNull null
        Stroke4(m["by"]?.toString() ?: "", m["p"]?.toString() ?: "", (m["at"] as? Number)?.toLong() ?: 0L)
    } ?: emptyList()

    fun sketchTask(day: String) = sheet(day).get()

    fun listenSketch(day: String, onChange: (List<Stroke4>) -> Unit): () -> Unit {
        val r = sheet(day).addSnapshotListener { s, _ -> if (s != null) onChange(strokesFrom(s.data)) }
        return { r.remove() }
    }

    /** Streams every day's sketch sheet that contains at least one stroke, newest first. */
    fun listenAllSketches(onChange: (List<Pair<String, List<Stroke4>>>) -> Unit): () -> Unit {
        val r = db.collection("sketch").addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val items = snap.documents
                .mapNotNull { doc ->
                    val strokes = strokesFrom(doc.data)
                    if (strokes.isEmpty()) null else doc.id to strokes
                }
                .sortedByDescending { it.first }
            onChange(items)
        }
        return { r.remove() }
    }

    fun addStroke(day: String, s: Stroke4) {
        sheet(day).set(mapOf("s" to FieldValue.arrayUnion(strokeMap(s))), SetOptions.merge())
    }

    fun removeStroke(day: String, s: Stroke4) {
        sheet(day).update("s", FieldValue.arrayRemove(strokeMap(s)))
    }

    // ---- walkie-talkie: short voice drops (base64 AAC), one latest doc per person ----

    fun walkieFrom(id: String, d: Map<String, Any?>): VoiceDrop? {
        val audio = d["audio"] as? String ?: return null
        return VoiceDrop(
            by = d["by"] as? String ?: id,
            audio = audio,
            ms = (d["ms"] as? Number)?.toInt() ?: 0,
            at = (d["at"] as? Number)?.toLong() ?: 0L,
        )
    }

    fun walkieTask() = db.collection("walkie").get()

    fun listenWalkie(onChange: (Map<String, VoiceDrop>) -> Unit): () -> Unit {
        val r = db.collection("walkie").addSnapshotListener { s, _ ->
            if (s != null) onChange(s.documents.mapNotNull { d -> d.data?.let { walkieFrom(d.id, it) }?.let { d.id to it } }.toMap())
        }
        return { r.remove() }
    }

    fun setWalkie(name: String, audioBase64: String, ms: Int, onDone: (Boolean) -> Unit = {}) {
        db.collection("walkie").document(name)
            .set(mapOf("by" to name, "audio" to audioBase64, "ms" to ms, "at" to System.currentTimeMillis()))
            .addOnCompleteListener { onDone(it.isSuccessful) }
    }

    // ---- now playing: passive music state from NotificationListenerService ----

    fun nowPlayingFrom(id: String, d: Map<String, Any?>): NowPlaying? {
        val title = d["title"] as? String ?: return null
        return NowPlaying(
            by = id,
            title = title,
            artist = d["artist"] as? String ?: "",
            app = d["app"] as? String ?: "",
            color = (d["color"] as? Number)?.toInt() ?: 0xFFFF3D00.toInt(),
            playing = d["playing"] as? Boolean ?: false,
            at = (d["at"] as? Number)?.toLong() ?: 0L,
            posMs = (d["posMs"] as? Number)?.toLong() ?: 0L,
            durMs = (d["durMs"] as? Number)?.toLong() ?: 0L,
            posAt = (d["posAt"] as? Number)?.toLong() ?: 0L,
        )
    }

    fun nowPlayingTask() = db.collection("nowplaying").get()

    fun listenNowPlaying(onChange: (Map<String, NowPlaying>) -> Unit): () -> Unit {
        val r = db.collection("nowplaying").addSnapshotListener { s, _ ->
            if (s != null) onChange(s.documents.mapNotNull { d -> d.data?.let { nowPlayingFrom(d.id, it) }?.let { d.id to it } }.toMap())
        }
        return { r.remove() }
    }

    fun setNowPlaying(
        name: String,
        title: String,
        artist: String,
        app: String,
        color: Int,
        playing: Boolean,
        posMs: Long = 0L,
        durMs: Long = 0L,
        posAt: Long = System.currentTimeMillis(),
    ) {
        val now = System.currentTimeMillis()
        db.collection("nowplaying").document(name).set(
            mapOf(
                "title" to title.take(160),
                "artist" to artist.take(160),
                "app" to app.take(40),
                "color" to color,
                "playing" to playing,
                "at" to now,
                "posMs" to posMs.coerceAtLeast(0L),
                "durMs" to durMs.coerceAtLeast(0L),
                "posAt" to posAt,
            ),
        )
    }

    // ---- daily listening recap & heavy rotation ----

    @Suppress("UNCHECKED_CAST")
    fun listenListenLogs(onChange: (Map<String, List<ListenEntry>>) -> Unit): () -> Unit {
        val r = db.collection("listenlog").addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val out = snap.documents.associate { doc ->
                val list = (doc.data?.get("items") as? List<*>)?.mapNotNull { raw ->
                    val m = raw as? Map<*, *> ?: return@mapNotNull null
                    val title = m["t"]?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    ListenEntry(
                        title = title,
                        artist = m["a"]?.toString() ?: "",
                        app = m["app"]?.toString() ?: "",
                        day = m["d"]?.toString() ?: "",
                        count = (m["c"] as? Number)?.toInt() ?: 1,
                        at = (m["at"] as? Number)?.toLong() ?: 0L,
                    )
                }.orEmpty()
                doc.id to list
            }
            onChange(out)
        }
        return { r.remove() }
    }

    @Suppress("UNCHECKED_CAST")
    fun recordListen(name: String, title: String, artist: String, app: String) {
        val day = today()
        val now = System.currentTimeMillis()
        val ref = db.collection("listenlog").document(name)
        ref.get().addOnSuccessListener { snap ->
            val current = ((snap.data?.get("items") as? List<*>)?.mapNotNull { raw ->
                val m = raw as? Map<*, *> ?: return@mapNotNull null
                val t = m["t"]?.toString() ?: return@mapNotNull null
                val a = m["a"]?.toString() ?: ""
                val d = m["d"]?.toString() ?: ""
                val c = (m["c"] as? Number)?.toInt() ?: 1
                val at = (m["at"] as? Number)?.toLong() ?: 0L
                if (d != day) null else mutableMapOf<String, Any>("t" to t, "a" to a, "app" to (m["app"]?.toString() ?: ""), "d" to d, "c" to c, "at" to at)
            } ?: emptyList()).toMutableList()

            val existing = current.firstOrNull {
                (it["t"] as String).equals(title, ignoreCase = true) && (it["a"] as String).equals(artist, ignoreCase = true)
            }
            if (existing != null) {
                existing["c"] = (existing["c"] as Int) + 1
                existing["at"] = now
            } else {
                current.add(0, mutableMapOf("t" to title.take(120), "a" to artist.take(120), "app" to app.take(40), "d" to day, "c" to 1, "at" to now))
            }
            ref.set(mapOf("items" to current.sortedByDescending { it["at"] as Long }.take(40)))
        }
    }

    // ---- Dots & Boxes async matches ----

    fun listenDotsBoxes(onChange: (List<DbGame>) -> Unit): () -> Unit {
        val r = db.collection("dotsboxes").addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val list = snap.documents.mapNotNull { d -> d.data?.let { dbGameFrom(d.id, it) } }
                .sortedByDescending { it.updatedAt }
            onChange(list)
        }
        return { r.remove() }
    }

    fun saveDotsBoxes(g: DbGame) {
        db.collection("dotsboxes").document(g.id).set(dbGameToMap(g))
    }

    fun deleteDotsBoxes(id: String) {
        db.collection("dotsboxes").document(id).delete()
    }

    // ---- Pool 3D async matches ----

    fun listenPool3D(onChange: (List<Pool3DOnlineGame>) -> Unit): () -> Unit {
        val r = db.collection("pool3d").addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val list = snap.documents.mapNotNull { d -> d.data?.let { pool3dOnlineFrom(d.id, it) } }
                .sortedByDescending { it.updatedAt }
            onChange(list)
        }
        return { r.remove() }
    }

    fun savePool3D(g: Pool3DOnlineGame) {
        db.collection("pool3d").document(g.id).set(pool3dOnlineToMap(g))
    }

    fun deletePool3D(id: String) {
        db.collection("pool3d").document(id).delete()
    }

    // ---- Daily Word spoiler-free runs ----

    @Suppress("UNCHECKED_CAST")
    fun listenDailyWord(day: String, onChange: (Map<String, DailyWordEntry>) -> Unit): () -> Unit {
        val r = db.collection("dailyword").document(day).addSnapshotListener { snap, _ ->
            val raw = snap?.data ?: run { onChange(emptyMap()); return@addSnapshotListener }
            val out = LinkedHashMap<String, DailyWordEntry>()
            raw.forEach { (k, v) ->
                if (k !in ORDER) return@forEach
                val m = v as? Map<*, *> ?: return@forEach
                val rows = (m["g"] as? List<*>)?.map { it.toString() }.orEmpty()
                out[k] = DailyWordEntry(
                    by = k,
                    rows = rows,
                    solved = m["s"] as? Boolean ?: false,
                    tries = (m["n"] as? Number)?.toInt() ?: rows.size,
                    at = (m["at"] as? Number)?.toLong() ?: 0L,
                )
            }
            onChange(out)
        }
        return { r.remove() }
    }

    fun saveDailyWord(day: String, by: String, rows: List<String>, solved: Boolean) {
        db.collection("dailyword").document(day).set(
            mapOf(by to mapOf("g" to rows, "s" to solved, "n" to rows.size, "at" to System.currentTimeMillis())),
            SetOptions.merge(),
        )
    }

    // ---- proposals: changes that wait for others to agree (numbers in Votes.kt and firestore.rules) ----

    private fun proposal(id: String) = db.collection("proposals").document(id)

    fun listenProposals(onChange: (List<Proposal>) -> Unit): () -> Unit {
        val r = db.collection("proposals").addSnapshotListener { s, _ ->
            if (s != null) onChange(
                s.documents.mapNotNull { d ->
                    @Suppress("UNCHECKED_CAST")
                    Proposal(
                        action = d.getString("action") ?: return@mapNotNull null,
                        target = d.getString("target") ?: return@mapNotNull null,
                        game = d.getString("game") ?: "",
                        match = d.getLong("match") ?: 0L,
                        by = d.getString("by") ?: "",
                        cut = d.getLong("cut") ?: 0L,
                        approvals = (d.get("approvals") as? Map<*, *>)?.keys?.map { it.toString() }?.toSet() ?: emptySet(),
                        after = d.get("after") as? Map<String, Any?>,
                    )
                },
            )
        }
        return { r.remove() }
    }

    fun propose(p: Proposal) {
        // a second edit of the same session replaces the one still waiting
        if (p.action == "edit") proposal(p.id).delete()
        val doc = mutableMapOf<String, Any>(
            "action" to p.action,
            "target" to p.target,
            "game" to p.game,
            "match" to p.match,
            "by" to p.by,
            "cut" to p.cut,
            "approvals" to mapOf(p.by to true),
        )
        p.after?.let { doc["after"] = it }
        proposal(p.id).set(doc)
    }

    fun proposeEdit(m: LoggedMatch, by: String) =
        propose(Proposal("edit", m.id.toString(), m.game, m.id, by, after = matchMap(m)))

    /** The approval that reaches the number also carries the change out. */
    fun approve(p: Proposal, me: String) {
        proposal(p.id).update(FieldPath.of("approvals", me), true)
            .addOnSuccessListener { if (p.approvals.size + 1 >= p.need) carryOut(p) }
    }

    fun withdraw(p: Proposal, me: String) {
        if (p.approvals == setOf(me)) proposal(p.id).delete()
        else proposal(p.id).update(FieldPath.of("approvals", me), FieldValue.delete())
    }

    fun reject(p: Proposal) {
        proposal(p.id).delete()
    }

    fun carryOut(p: Proposal) {
        // a passed end is the season break itself: it stays where it is
        if (p.action == "end") return
        val b = db.batch()
        val match = db.collection("matches").document(p.target)
        when (p.action) {
            "delete" -> b.delete(match)
            "edit" -> b.set(match, p.after ?: return)
            "reopen" -> b.delete(proposal(p.target))
        }
        b.delete(proposal(p.id))
        b.commit()
    }

    // ---- stories: the app only asks; a scheduled job writes them (see tools/story) ----

    /** Live stories, one per match id. */
    fun listenStories(onChange: (List<MatchStory>) -> Unit): () -> Unit {
        val r = db.collection("stories").addSnapshotListener { s, _ ->
            if (s != null) onChange(
                s.documents.mapNotNull { d ->
                    val id = d.id.toLongOrNull() ?: return@mapNotNull null
                    val text = d.getString("text") ?: return@mapNotNull null
                    MatchStory(
                        id = id,
                        title = d.getString("title") ?: "",
                        text = text,
                        model = d.getString("model") ?: "",
                        at = d.getLong("at") ?: 0L,
                        hash = d.getString("hash") ?: "",
                    )
                },
            )
        }
        return { r.remove() }
    }

    /** Where each story request stands: pending, writing, done or error. */
    fun listenStoryRequests(onChange: (Map<Long, String>) -> Unit): () -> Unit {
        val r = db.collection("storyRequests").addSnapshotListener { s, _ ->
            if (s != null) onChange(
                s.documents.mapNotNull { d ->
                    val id = d.id.toLongOrNull() ?: return@mapNotNull null
                    id to (d.getString("status") ?: "pending")
                }.toMap(),
            )
        }
        return { r.remove() }
    }

    // ---- live games: the phone that is logging one describes it, the others can follow ----

    fun publishLive(s: LiveSession) {
        db.collection("live").document(s.id).set(
            mapOf(
                "game" to s.game,
                "title" to s.title,
                "by" to s.by,
                "frames" to s.frames,
                "ballsLeft" to s.ballsLeft,
                "frameNo" to s.frameNo,
                "state" to s.state,
                "startedAt" to s.startedAt,
                "updatedAt" to s.updatedAt,
            ),
        )
    }

    private fun liveFrom(d: DocumentSnapshot): LiveSession? {
        val state = d.getString("state") ?: return null
        fun counts(key: String): Map<String, Int> =
            (d.get(key) as? Map<*, *>)?.entries?.associate { it.key.toString() to ((it.value as? Number)?.toInt() ?: 0) } ?: emptyMap()
        return LiveSession(
            id = d.id,
            game = d.getString("game") ?: "pool",
            title = d.getString("title") ?: "",
            by = d.getString("by") ?: "",
            frames = counts("frames"),
            ballsLeft = counts("ballsLeft"),
            frameNo = (d.getLong("frameNo") ?: 1L).toInt(),
            state = state,
            startedAt = d.getLong("startedAt") ?: 0L,
            updatedAt = d.getLong("updatedAt") ?: 0L,
        )
    }

    fun listenLive(onChange: (List<LiveSession>) -> Unit): () -> Unit {
        val r = db.collection("live").addSnapshotListener { s, _ ->
            if (s != null) onChange(s.documents.mapNotNull { liveFrom(it) })
        }
        return { r.remove() }
    }

    fun listenLiveDoc(id: String, onChange: (LiveSession?) -> Unit): () -> Unit {
        val r = db.collection("live").document(id).addSnapshotListener { d, _ ->
            if (d != null) onChange(if (d.exists()) liveFrom(d) else null)
        }
        return { r.remove() }
    }

    fun requestStory(m: LoggedMatch, facts: String, hash: String, by: String, voice: String = "journal") {
        db.collection("storyRequests").document(m.id.toString()).set(
            mapOf(
                "game" to m.game,
                "title" to m.title,
                "facts" to facts,
                "hash" to hash,
                "voice" to voice,
                "by" to by,
                "status" to "pending",
                "requestedAt" to System.currentTimeMillis(),
            ),
        )
    }
}

data class MatchStory(val id: Long, val title: String, val text: String, val model: String, val at: Long, val hash: String)
