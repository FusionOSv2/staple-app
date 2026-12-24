package os.fusion.staple

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** staple#404: both widgets laid out at real home-screen sizes. Nothing of ours is cut off, at any size or text setting. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
class WidgetFitTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val at = 1_766_150_000_000L

    /** Every plain thing the widgets say, and one long title. */
    private val words = listOf(
        WidgetSnapshot(WidgetStatus.Ok, 0, null, at), WidgetSnapshot(WidgetStatus.Ok, 1, "Pair this phone?", at), WidgetSnapshot(WidgetStatus.Ok, 128, "Release 12", at),
        WidgetSnapshot(WidgetStatus.Unreachable, checkedAt = at), WidgetSnapshot(WidgetStatus.Waiting, checkedAt = at), WidgetSnapshot(WidgetStatus.NotPaired),
    ).map { widgetNow(it, at) } + widgetNow(WidgetSnapshot(WidgetStatus.Ok, 3, null, at), at + 24 * 60 * 60 * 1000L)
    private val long = widgetNow(WidgetSnapshot(WidgetStatus.Ok, 3, "Approve the weekly backup schedule for every machine in the office, starting on Sunday", at), at)

    private fun laidOut(form: WidgetForm, w: Float, h: Float, text: WidgetText): View {
        val d = context.resources.displayMetrics.density
        val parent = FrameLayout(context)
        val view = WidgetViews.at(context, form, form.fitting(w, h), text).apply(context, parent)
        parent.addView(view)
        repeat(3) {
            parent.measure(MeasureSpec.makeMeasureSpec((w * d).toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((h * d).toInt(), MeasureSpec.EXACTLY))
            parent.layout(0, 0, parent.measuredWidth, parent.measuredHeight)
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        return parent
    }

    private fun texts(v: View): List<TextView> = when (v) {
        is TextView -> listOf(v).filter { it.isShown || it.visibility == View.VISIBLE }
        is ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun check(where: String, v: View, longTitle: Boolean) {
        val all = texts(v)
        assertTrue(where, all.isNotEmpty())
        for (t in all) {
            val say = "$where: \"${t.text}\" at ${t.textSize / context.resources.displayMetrics.density}dp in ${t.width}x${t.height}"
            val l = t.layout
            assertTrue("$say is cut top or bottom (${l.height})", l.height <= t.height - t.paddingTop - t.paddingBottom)
            if (longTitle && t.id == R.id.widget_line) continue
            for (i in 0 until l.lineCount) {
                assertEquals("$say is shortened", 0, l.getEllipsisCount(i))
                assertTrue("$say is too wide", l.getLineMax(i) <= t.width + 1)   // without the space a line wraps at
                val end = l.getLineEnd(i)
                assertTrue("$say breaks inside a word", end == t.text.length || t.text[end - 1].isWhitespace())
            }
        }
    }

    private fun checkAll() {
        for (form in WidgetForm.entries) {
            val sizes = form.sizes.map { it.w to it.h } + listOf(130f to 110f, 130f to 220f, 160f to 180f, 203f to 110f, 276f to 102f, 340f to 200f, 420f to 420f)
            for ((w, h) in sizes) {
                for (t in words) check("$form ${w}x$h", laidOut(form, w, h, t), longTitle = false)
                check("$form ${w}x$h long", laidOut(form, w, h, long), longTitle = true)
            }
        }
    }

    @Test fun nothingIsCutOff() = checkAll()

    @Test fun nothingIsCutOffWithBigText() {
        for (scale in listOf(1.3f, 2.0f)) { RuntimeEnvironment.setFontScale(scale); checkAll() }
    }

    @Test fun theBiggestSizeThatFitsIsUsed() {
        assertEquals(110f, WidgetForm.Jarvis.fitting(130f, 169f).w)
        assertFalse(WidgetForm.Jarvis.fitting(130f, 169f).line)
        assertTrue(WidgetForm.Jarvis.fitting(130f, 170f).line)
        assertEquals(WidgetForm.Staple.sizes.first(), WidgetForm.Staple.fitting(60f, 30f))
    }

    @Test fun eachPartOpensItsOwnPlace() {
        val v = laidOut(WidgetForm.Jarvis, 160f, 180f, words[0])
        val app = shadowOf(RuntimeEnvironment.getApplication())
        fun tap(id: Int): android.content.Intent { v.findViewById<View>(id).performClick(); shadowOf(android.os.Looper.getMainLooper()).idle(); return app.nextStartedActivity }
        val talk = tap(R.id.widget_talk); val new = tap(R.id.widget_new_chat); val rest = tap(R.id.widget_root)
        assertEquals(listOf("Talk", "NewChat"), listOf(talk, new).map { it.getStringExtra("door") })
        assertEquals(listOf(JarvisActivity::class.java.name, JarvisActivity::class.java.name, MainActivity::class.java.name), listOf(talk, new, rest).map { it.component!!.className })
        assertEquals("Talk to JARVIS", v.findViewById<View>(R.id.widget_talk).contentDescription)
    }

    private fun picture(name: String, form: WidgetForm, w: Float, h: Float, text: WidgetText) {
        val v = laidOut(form, w, h, text)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        b.captureRoboImage("build/outputs/screenshots/$name.png")
    }

    private fun pictures(mode: String) {
        picture("30_jarvis_2x2_clear_$mode", WidgetForm.Jarvis, 160f, 180f, words[0])
        picture("31_jarvis_2x2_many_$mode", WidgetForm.Jarvis, 160f, 180f, long)
        picture("32_jarvis_smallest_$mode", WidgetForm.Jarvis, 110f, 100f, words[0])
        picture("33_jarvis_wide_$mode", WidgetForm.Jarvis, 340f, 200f, long)
        picture("34_jarvis_unreachable_$mode", WidgetForm.Jarvis, 160f, 180f, words[3])
        picture("35_jarvis_old_$mode", WidgetForm.Jarvis, 160f, 180f, words.last())
        picture("36_staple_2x2_clear_$mode", WidgetForm.Staple, 130f, 110f, words[0])
        picture("37_staple_3x1_many_$mode", WidgetForm.Staple, 203f, 80f, long)
        picture("38_staple_smallest_$mode", WidgetForm.Staple, 110f, 40f, words[0])
    }

    @Test fun picturesLight() = pictures("light")
    @Test @Config(qualifiers = "w411dp-h915dp-night-xhdpi") fun picturesDark() = pictures("dark")
    @Test fun picturesBigText() { RuntimeEnvironment.setFontScale(2.0f); pictures("large_text") }
}
