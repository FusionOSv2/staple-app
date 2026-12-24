package os.fusion.staple

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi

/** One size a widget is drawn for: used when the widget is at least this wide and tall (dp), and it says what there's room for. */
internal data class WidgetSize(val w: Float, val h: Float, val line: Boolean, val footer: Boolean)

/** The two home-screen widgets: the same words from the same snapshot, and JARVIS's has the two buttons (staple#404). */
internal enum class WidgetForm(val provider: Class<out FeedWidget>, val layout: Int, val sizes: List<WidgetSize>) {
    Staple(StapleWidget::class.java, R.layout.staple_widget, listOf(
        WidgetSize(110f, 40f, line = false, footer = false),
        WidgetSize(110f, 70f, line = false, footer = true),
        WidgetSize(110f, 110f, line = true, footer = true),
    )),
    Jarvis(JarvisWidget::class.java, R.layout.jarvis_widget, listOf(
        WidgetSize(110f, 100f, line = false, footer = true),
        WidgetSize(110f, 170f, line = true, footer = true),
    ));

    /** The biggest size that fits, or the smallest there is. */
    fun fitting(w: Float, h: Float): WidgetSize = sizes.lastOrNull { it.w <= w && it.h <= h } ?: sizes.first()
}

internal object WidgetViews {
    /** One set of views per size, so the launcher swaps them itself when the Fold opens or he resizes it (Android 12 on). */
    @RequiresApi(Build.VERSION_CODES.S)
    fun allSizes(context: Context, form: WidgetForm, text: WidgetText): RemoteViews =
        RemoteViews(form.sizes.associate { SizeF(it.w, it.h) to at(context, form, it, text) })

    fun at(context: Context, form: WidgetForm, size: WidgetSize, text: WidgetText): RemoteViews =
        RemoteViews(context.packageName, form.layout).apply {
            setTextViewText(R.id.widget_headline, text.headline)
            setTextViewText(R.id.widget_line, text.line)
            setTextViewText(R.id.widget_footer, text.footer)
            setViewVisibility(R.id.widget_line, if (size.line && text.line.isNotEmpty()) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.widget_footer, if (size.footer && text.footer.isNotEmpty()) View.VISIBLE else View.GONE)
            setOnClickPendingIntent(R.id.widget_root, tap(context, 0, Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)))
            if (form == WidgetForm.Jarvis) {
                setOnClickPendingIntent(R.id.widget_talk, tap(context, 1, JarvisActivity.intent(context, JarvisDoor.Talk)))
                setOnClickPendingIntent(R.id.widget_new_chat, tap(context, 2, JarvisActivity.intent(context, JarvisDoor.NewChat)))
            }
        }

    /** Each tap has its own number: Android treats intents that differ only in their extras as the same one. */
    private fun tap(context: Context, number: Int, intent: Intent): PendingIntent =
        PendingIntent.getActivity(context, number, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}
