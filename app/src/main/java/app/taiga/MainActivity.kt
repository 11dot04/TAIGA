package app.taiga

import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.TileService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge

/** A screen something outside the app asked for, such as a widget tap. */
object Opened {
    var target by mutableStateOf<String?>(null)
}

class MainActivity : ComponentActivity() {
    private fun routeFrom(intent: Intent?): String? = when {
        intent == null -> null
        intent.action == TileService.ACTION_QS_TILE_PREFERENCES -> "walkie"
        else -> intent.getStringExtra("open")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Opened.target = routeFrom(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) Opened.target = routeFrom(intent)
        val sil = Sil.load(applicationContext)
        val art = Art.load(applicationContext)
        setContent { App(sil, art) }
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.visible = true
    }

    override fun onStop() {
        AppVisibility.visible = false
        super.onStop()
    }
}

/** True while TAIGA is on screen. The Ludo watcher stays quiet then, so it never reads TAIGA's own pages. */
object AppVisibility {
    @Volatile
    var visible: Boolean = false
}
