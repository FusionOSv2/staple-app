package os.fusion.staple

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * #252: a home-screen widget fed by the same signed feed as the app: how many things need Warwick, and the newest one's
 * title. Tapping it opens the app on Home. WorkManager refreshes it every 30 minutes (no polling of its own); the app
 * refreshes it whenever the app itself refreshes.
 */
abstract class FeedWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Widgets.renderAll(context)
        WidgetRefresh.now(context)
    }

    /** Before Android 12 the launcher can't choose a size by itself, so it's drawn again. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.renderAll(context)

    override fun onEnabled(context: Context) = WidgetRefresh.syncSchedule(context)
    override fun onDisabled(context: Context) = WidgetRefresh.syncSchedule(context)
}

class StapleWidget : FeedWidget()

/** staple#404: the same count, with Talk and New chat buttons that go straight to JARVIS. */
class JarvisWidget : FeedWidget()

internal object Widgets {
    private fun ids(context: Context, form: WidgetForm): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, form.provider))

    fun any(context: Context): Boolean = WidgetForm.entries.any { ids(context, it).isNotEmpty() }

    /** Show the last snapshot on every widget, if there are any. */
    fun renderAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val text = widgetNow(WidgetStore(context).load(), System.currentTimeMillis())
        for (form in WidgetForm.entries) {
            val ids = ids(context, form)
            if (ids.isEmpty()) continue
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) manager.updateAppWidget(ids, WidgetViews.allSizes(context, form, text))
            else for (id in ids) {
                val o = manager.getAppWidgetOptions(id)
                val size = form.fitting(
                    o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat(),
                    o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).toFloat(),
                )
                manager.updateAppWidget(id, WidgetViews.at(context, form, size, text))
            }
        }
    }
}

/** The widget's last snapshot, in the app's private storage. */
class WidgetStore(context: Context) {
    private val p = context.getSharedPreferences("staple-widget", Context.MODE_PRIVATE)

    fun save(s: WidgetSnapshot) {
        p.edit().putString("status", s.status.name).putInt("count", s.count).putString("newest", s.newestTitle).putLong("checkedAt", s.checkedAt).apply()
    }

    fun load(): WidgetSnapshot {
        val status = runCatching { WidgetStatus.valueOf(p.getString("status", null) ?: "") }.getOrDefault(WidgetStatus.NotPaired)
        return WidgetSnapshot(status, p.getInt("count", 0), p.getString("newest", null), p.getLong("checkedAt", 0))
    }
}

/** Ask the feed once and update the widget. Failures become a plain state, never a retry loop. */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        WidgetRefresh.fetch(applicationContext)
        return Result.success()
    }
}

object WidgetRefresh {
    private const val PERIODIC = "staple-widget-refresh"
    private const val ONCE = "staple-widget-refresh-now"

    /** Every 30 minutes while a widget is placed or notifications are enabled for a paired phone. WorkManager batches it with other work. */
    fun schedule(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WidgetRefreshWorker>(30, TimeUnit.MINUTES).build(),
        )
    }

    /** Keep the 30-minute check scheduled while a widget exists or notifications are wanted while paired. */
    fun syncSchedule(context: Context) {
        val prefs = Prefs(context)
        val paired = prefs.serverUrl != null && prefs.deviceId != null
        val wantNotifications = paired && NotificationStore(context).enabled
        if (Widgets.any(context) || wantNotifications) schedule(context) else cancel(context)
    }

    fun now(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WidgetRefreshWorker>().build())
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

    /** One signed feed call with the device key (no fingerprint needed), saved, shown, and checked for notifications. */
    suspend fun fetch(context: Context) {
        val prefs = Prefs(context)
        val url = prefs.serverUrl
        val id = prefs.deviceId
        val now = System.currentTimeMillis()
        var freshFeed: Feed? = null
        val snapshot = if (url == null || id == null) WidgetSnapshot(WidgetStatus.NotPaired) else try {
            val feed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { StapleApi(url, KeystoreSigner.device()).feed(id) }
            freshFeed = feed
            snapshotOf(feed, now)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            snapshotOfFailure(e, now)
        }
        show(context, snapshot)
        freshFeed?.let { feed ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                NeedsYouNotifier.checkAndNotify(context, feed)
            }
        }
    }

    /** Save a snapshot and redraw the widgets. The app calls this after its own refreshes. */
    fun show(context: Context, snapshot: WidgetSnapshot) {
        WidgetStore(context).save(snapshot)
        Widgets.renderAll(context)
    }
}
