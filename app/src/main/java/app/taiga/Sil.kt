package app.taiga

import android.content.Context
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import org.json.JSONObject

/** The wordmark and the four silhouettes, all in one coordinate space (viewBox 0 610 1914 600). */
class Sil(
    val wordmark: Path,
    val figs: Map<String, Path>,
    val heads: Map<String, Float>,
    val bounds: Map<String, Rect>,
) {
    companion object {
        const val W = 1914f
        const val H = 600f
        const val TOP = 610f

        fun load(ctx: Context): Sil {
            val j = JSONObject(ctx.assets.open("sil.json").bufferedReader().use { it.readText() })
            fun path(d: String) = PathParser().parsePathString(d).toPath()
            val figsJ = j.getJSONObject("figs")
            val headsJ = j.getJSONObject("heads")
            val figs = PLAYERS.associateWith { path(figsJ.getString(it)) }
            return Sil(
                wordmark = path(j.getString("wm")),
                figs = figs,
                heads = PLAYERS.associateWith { headsJ.getDouble(it).toFloat() },
                bounds = figs.mapValues { it.value.getBounds() },
            )
        }
    }
}
