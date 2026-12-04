package app.taiga

import android.content.Context
import android.util.Base64
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.vector.PathParser
import org.json.JSONArray
import org.json.JSONObject

/**
 * Halftone portraits (dots in a 400 x 500 space: x, y, radius) and the trophy outlines (40 x 60 box).
 * Trophy order: 0 Pen-Fighting League, 1 Ludo, 2 Digit War, 3 Hand Cricket, 4 Cutthroat Pool.
 */
class Art(val portraits: Map<String, FloatArray>, val cups: List<Path>) {
    companion object {
        const val PW = 400f
        const val PH = 500f

        fun load(ctx: Context): Art {
            val pj = JSONObject(ctx.assets.open("portraits.json").bufferedReader().use { it.readText() })
            val portraits = PLAYERS.associateWith { n ->
                val b = Base64.decode(pj.getString(n), Base64.DEFAULT)
                val count = b.size / 5
                val a = FloatArray(count * 3)
                for (i in 0 until count) {
                    fun u(j: Int) = b[i * 5 + j].toInt() and 0xFF
                    a[i * 3] = (u(0) * 256 + u(1)) / 10f
                    a[i * 3 + 1] = (u(2) * 256 + u(3)) / 10f
                    a[i * 3 + 2] = u(4) / 50f
                }
                a
            }
            val cj = JSONArray(ctx.assets.open("cups.json").bufferedReader().use { it.readText() })
            val cups = (0 until cj.length()).map { i ->
                PathParser().parsePathString(cj.getString(i)).toPath().apply { fillType = PathFillType.EvenOdd }
            }
            return Art(portraits, cups)
        }
    }
}
