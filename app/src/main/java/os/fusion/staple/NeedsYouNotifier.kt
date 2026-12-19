package os.fusion.staple

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Persists notification settings and seen/notified item IDs across restarts and reboots. */
class NotificationStore(context: Context) {
    private val p = context.getSharedPreferences("staple-notifications", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = p.getBoolean("enabled", true)
        set(v) { p.edit().putBoolean("enabled", v).apply() }

    var permissionAsked: Boolean
        get() = p.getBoolean("permissionAsked", false)
        set(v) { p.edit().putBoolean("permissionAsked", v).apply() }

    fun loadSeen(): Set<String> = decodeSeenIds(p.getString("seenIds", null))

    /** Called off the main thread; commit() flushes before returning so a kill or reboot won't re-notify. */
    @SuppressLint("ApplySharedPref")
    fun saveSeen(ids: Set<String>) {
        p.edit().putString("seenIds", encodeSeenIds(ids)).commit()
    }

    fun clearSeen() {
        p.edit().remove("seenIds").apply()
    }
}

/** Posts at most one summary notification when the background feed check finds new needsYou items. */
object NeedsYouNotifier {
    const val CHANNEL_ID = "needs-you"
    private const val NOTIFICATION_ID = 1001
    private val lock = Any()

    /** True on Android 12 and below, or when Android 13+ POST_NOTIFICATIONS is granted. */
    fun hasRuntimePermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** True when the OS allows Staple to post to the "Needs you" notification channel. */
    fun areAlertsAllowed(context: Context): Boolean {
        if (!hasRuntimePermission(context)) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!manager.areNotificationsEnabled()) return false
        val channel = manager.getNotificationChannel(CHANNEL_ID)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_channel_description)
        }
        manager.createNotificationChannel(channel)
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    /** Record items Warwick just saw in the app so they won't trigger a background notification later. */
    fun markSeen(context: Context, feed: Feed) {
        synchronized(lock) {
            val store = NotificationStore(context)
            val seen = store.loadSeen()
            val updated = mergeSeenIds(seen, feed.needsYou.map { it.id })
            if (updated != seen) store.saveSeen(updated)
        }
        cancel(context)
    }

    /** Check a background feed result, notify once for new items if allowed, and persist seen IDs. */
    fun checkAndNotify(context: Context, feed: Feed): Boolean {
        synchronized(lock) {
            val store = NotificationStore(context)
            val seen = store.loadSeen()
            val decision = decideNotification(
                feed = feed,
                alreadySeen = seen,
                enabled = store.enabled,
                canNotify = areAlertsAllowed(context),
            )
            val message = decision.message
            if (message == null) {
                if (decision.seenIds != seen) store.saveSeen(decision.seenIds)
                return false
            }
            val shown = show(context, message)
            if (shown) store.saveSeen(decision.seenIds)
            return shown
        }
    }

    private fun show(context: Context, message: NotificationMessage): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!manager.areNotificationsEnabled()) return false
        ensureChannel(context)
        val channel = manager.getNotificationChannel(CHANNEL_ID)
        if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) return false
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_staple)
            .setContentTitle(message.title)
            .setContentText(message.body)
            .setStyle(Notification.BigTextStyle().bigText(message.body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .build()
        return try {
            manager.notify(NOTIFICATION_ID, notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }
}
