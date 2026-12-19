package os.fusion.staple

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * #252: the home-screen widget. How many things need Warwick and the newest one's title, from the same signed feed as
 * the app. Tapping it opens the app on Home. WorkManager refreshes it every 30 minutes (no polling of its own); the app
 * refreshes it whenever the app itself refreshes.
 */
class StapleWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids)
        WidgetRefresh.now(context)
    }

    override fun onEnabled(context: Context) = WidgetRefresh.schedule(context)
    override fun onDisabled(context: Context) = WidgetRefresh.cancel(context)

    companion object {
        /** Show the last snapshot on every Staple widget, if there are any. */
        fun renderAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, StapleWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        fun hasWidgets(context: Context): Boolean =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, StapleWidget::class.java)).isNotEmpty()

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val text = widgetText(WidgetStore(context).load())
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val views = RemoteViews(context.packageName, R.layout.staple_widget).apply {
                setTextViewText(R.id.widget_headline, text.headline)
                setTextViewText(R.id.widget_line, text.line)
                setTextViewText(R.id.widget_footer, text.footer)
                setOnClickPendingIntent(R.id.widget_root, open)
            }
            manager.updateAppWidget(ids, views)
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

    /** Every 30 minutes while a widget is on the home screen. WorkManager batches it with other work. */
    fun schedule(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WidgetRefreshWorker>(30, TimeUnit.MINUTES).build(),
        )
    }

    fun now(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WidgetRefreshWorker>().build())
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

    /** One signed feed call with the device key (no fingerprint needed), saved and shown. */
    suspend fun fetch(context: Context) {
        val prefs = Prefs(context)
        val url = prefs.serverUrl
        val id = prefs.deviceId
        val now = System.currentTimeMillis()
        val snapshot = if (url == null || id == null) WidgetSnapshot(WidgetStatus.NotPaired) else try {
            snapshotOf(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { StapleApi(url, KeystoreSigner.device()).feed(id) }, now)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            snapshotOfFailure(e, now)
        }
        show(context, snapshot)
    }

    /** Save a snapshot and redraw the widgets. The app calls this after its own refreshes. */
    fun show(context: Context, snapshot: WidgetSnapshot) {
        WidgetStore(context).save(snapshot)
        StapleWidget.renderAll(context)
    }
}
