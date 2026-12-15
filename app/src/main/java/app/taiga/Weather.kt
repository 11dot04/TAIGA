package app.taiga

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import kotlin.math.roundToInt

/*
 * Where everyone says they are, and what it is doing there. The town is typed in by its owner:
 * nothing reads a phone's location. Weather is from open-meteo.com, which needs no key.
 */

/** @property up the last day this person piled on to the weather */
data class Place(val town: String, val lat: Double, val lon: Double, val up: String = "")

/** @property code a WMO weather code */
data class Sky(val temp: Int, val code: Int) {
    val fog get() = code == 45 || code == 48
    val rain get() = code in 51..67 || code in 80..82 || code >= 95
    val cold get() = temp <= 16
    val hot get() = temp >= 34
    val word get() = when {
        rain -> "RAIN"
        fog -> "FOG"
        code in 71..77 || code in 85..86 -> "SNOW"
        code >= 2 -> "CLOUD"
        else -> "CLEAR"
    }
}

object Weather {
    private fun json(url: String): JSONObject? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 4000
        c.readTimeout = 4000
        try {
            JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    /** The town with this name, or null. Not for the main thread. */
    fun find(name: String): Place? {
        val hit = json("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + URLEncoder.encode(name.trim(), "UTF-8"))
            ?.optJSONArray("results")?.optJSONObject(0) ?: return null
        return Place(hit.getString("name"), hit.getDouble("latitude"), hit.getDouble("longitude"))
    }

    /** Not for the main thread. */
    fun now(p: Place): Sky? {
        val cur = json("https://api.open-meteo.com/v1/forecast?latitude=${p.lat}&longitude=${p.lon}&current=temperature_2m,weather_code")
            ?.optJSONObject("current") ?: return null
        return Sky(cur.optDouble("temperature_2m").roundToInt(), cur.optInt("weather_code"))
    }
}

/**
 * The line for the moment. The same for everyone on the same day, so the widget and the app agree.
 * Add your own lines to any of these lists.
 */
fun weatherLine(skies: Map<String, Sky>): String {
    if (skies.isEmpty()) return "Set your town, saale."
    fun pick(list: List<String>) = list[LocalDate.now().dayOfYear % list.size]
    fun names(test: (Sky) -> Boolean) = ORDER.filter { n -> skies[n]?.let(test) == true }
    val rain = names { it.rain }
    val fog = names { it.fog }
    val cold = names { it.cold }
    val hot = names { it.hot }
    fun List<String>.joined() = if (size < 3) joinToString(" aur ") else "Sab"
    return when {
        rain.isNotEmpty() -> "${rain.joined()} ke yahan paani. " +
            pick(listOf("Kapde uthaye ki nahi, saale?", "It's fucking pouring, dawg.", "Ab bahar jaake dikhao, bc."))
        fog.isNotEmpty() -> "${fog.joined()} ke yahan fog. " +
            pick(listOf("Kuch dikh bhi raha hai, bc?", "Can't see shit out there.", "Ghar pe raho, hero mat bano."))
        cold.size >= 2 -> pick(
            listOf("It's fucking cold out, dawg.", "Thand gaand phaad hai aaj.", "Razai se kaun niklega, bc?", "Nahane ka plan cancel, saalo."),
        )
        cold.size == 1 -> "${cold[0]} jam raha hai. " + pick(listOf("Chai pi le, bc.", "Sweater pehen, saale.", "Sucks to be you, dawg."))
        hot.isNotEmpty() -> "${hot.joined()} ke yahan bhatti. " + pick(listOf("It's hot as balls.", "Pankha full, bc."))
        else -> pick(listOf("Mausam sahi hai. Bahana khatam, bc.", "Nice out. Touch some grass, saalo.", "Kuch nahi ho raha. Bakchodi karo."))
    }
}
