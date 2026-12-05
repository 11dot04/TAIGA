package app.taiga

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query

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
        else a.signInAnonymously().addOnCompleteListener { done(it.result?.user?.uid) }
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
                .addOnFailureListener { done("That code doesn’t match $name.") }
        }
    }

    /** Live plans, newest first. Returns a function that stops listening. */
    fun listenPlans(onChange: (List<Plan>) -> Unit): () -> Unit {
        val r = db.collection("plans").orderBy("at", Query.Direction.DESCENDING).addSnapshotListener { s, _ ->
            if (s != null) onChange(
                s.documents.mapNotNull { d ->
                    val id = d.id.toLongOrNull() ?: return@mapNotNull null
                    val votes = (d.get("votes") as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value.toString() } ?: emptyMap()
                    Plan(id, d.getString("t") ?: "", d.getString("d") ?: "", votes)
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
        db.collection("plans").document(id.toString()).update(FieldPath.of("votes", name), v)
    }

    fun removePlan(id: Long) {
        db.collection("plans").document(id.toString()).delete()
    }

    fun setFree(name: String, days: Set<String>) {
        db.collection("free").document(name).set(mapOf("days" to days.sorted()))
    }
}
