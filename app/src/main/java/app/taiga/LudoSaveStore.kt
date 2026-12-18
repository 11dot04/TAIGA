package app.taiga

import android.content.Context

/** Device-local unfinished game snapshot. It never writes to Firebase or match history. */
class LudoSaveStore(context: Context) {
    private val prefs = context.getSharedPreferences("taiga_ludo_game", Context.MODE_PRIVATE)

    fun load(): LudoState? {
        val raw = runCatching { prefs.getString(KEY, null) }.getOrNull() ?: run {
            prefs.edit().remove(KEY).apply()
            return null
        }
        val state = LudoStateCodec.decode(raw)
        if (state == null) prefs.edit().remove(KEY).apply()
        return state
    }

    fun save(state: LudoState) {
        prefs.edit().putString(KEY, LudoStateCodec.encode(state)).apply()
    }

    fun clear() { prefs.edit().remove(KEY).apply() }

    private companion object { const val KEY = "snapshot" }
}
