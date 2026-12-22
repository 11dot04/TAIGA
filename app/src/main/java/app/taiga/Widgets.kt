package app.taiga

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val TICK = "app.taiga.WIDGET_TICK"

/**
 * Home screen widgets. Android refreshes them on its own schedule, so each one also asks for a tick
 * about every quarter of an hour, and the app pushes a refresh whenever it sees something change.
 */
abstract class TaigaWidget : AppWidgetProvider() {
    /** Fetches and draws. Runs off the main thread. */
    abstract fun views(ctx: Context, compact: Boolean): RemoteViews

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == TICK) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, javaClass))
            if (ids.isNotEmpty()) onUpdate(context, manager, ids)
        } else super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val app = context.applicationContext
        app.getSystemService(AlarmManager::class.java).setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            tick(app),
        )
        val pending = goAsync()
        thread {
            try {
                val made = HashMap<Boolean, RemoteViews>()
                ids.forEach { id ->
                    // two cells wide or less (under about 180dp) gets the small layout
                    val w = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
                    val compact = w < 180
                    manager.updateAppWidget(id, made.getOrPut(compact) { views(app, compact) })
                }
            } catch (e: Exception) {
                // no signal or not signed in yet: keep what is showing
            } finally {
                pending?.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: android.os.Bundle) {
        onUpdate(context, manager, intArrayOf(id))
    }

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(tick(context.applicationContext))
    }

    private fun tick(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, javaClass).setAction(TICK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    protected fun open(ctx: Context, target: String, request: Int): PendingIntent = PendingIntent.getActivity(
        ctx, request,
        Intent(ctx, MainActivity::class.java).putExtra("open", target)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class WeatherWidget : TaigaWidget() {
    override fun views(ctx: Context, compact: Boolean): RemoteViews {
        val places = Tasks.await(Cloud.placesTask(), 5, TimeUnit.SECONDS).documents
            .mapNotNull { d -> d.data?.let { d.id to Cloud.placeFrom(it) } }.toMap()
        val skies = places.mapNotNull { (n, p) -> Weather.now(p)?.let { n to it } }.toMap()
        val v = RemoteViews(ctx.packageName, if (compact) R.layout.widget_weather_small else R.layout.widget_weather)
        v.setTextViewText(R.id.line, weatherLine(skies))
        v.setTextViewText(
            R.id.temps,
            if (compact) {
                ORDER.mapNotNull { n -> skies[n]?.let { "$n ${it.temp}°" } }.chunked(2).joinToString("\n") { it.joinToString("   ") }
            } else {
                ORDER.mapNotNull { n -> skies[n]?.let { "$n ${it.temp}° ${it.word}" } }.chunked(2)
                    .joinToString("\n") { it.joinToString("    ") }
            },
        )
        v.setOnClickPendingIntent(R.id.root, open(ctx, "weather", 1))
        return v
    }
}

class SketchWidget : TaigaWidget() {
    override fun views(ctx: Context, compact: Boolean): RemoteViews {
        val doc = Tasks.await(Cloud.sketchTask(today()), 7, TimeUnit.SECONDS)
        val v = RemoteViews(ctx.packageName, R.layout.widget_sketch)
        v.setImageViewBitmap(R.id.sheet, sketchBitmap(Cloud.strokesFrom(doc.data)))
        v.setOnClickPendingIntent(R.id.root, open(ctx, "sketch", 2))
        return v
    }
}

object Widgets {
    fun refresh(ctx: Context) {
        listOf(WeatherWidget::class.java, SketchWidget::class.java, NowPlayingWidget::class.java).forEach {
            ctx.sendBroadcast(Intent(ctx, it).setAction(TICK))
        }
    }
}
