package ir.alirezaoudi.yadkar.screenshots

import android.graphics.Bitmap
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.*
import ir.alirezaoudi.yadkar.widget.WidgetDay
import ir.alirezaoudi.yadkar.widget.WidgetStyle
import ir.alirezaoudi.yadkar.widget.WidgetTarget
import org.junit.Test
import java.util.Calendar
import kotlin.math.roundToInt

/** The launcher supplies ListView rows over Binder. Use a local adapter for LayoutLib only. */
class WidgetScreensTest : ScreenshotTestBase() {
    private class Target(val view: View) : WidgetTarget {
        override fun text(id: Int, value: String, color: Int, sp: Float) {
            view.findViewById<TextView>(id).apply { text = value; setTextColor(color); textSize = sp }
        }
        override fun tint(id: Int, color: Int) = view.findViewById<ImageView>(id).setColorFilter(color)
        override fun show(id: Int, visible: Boolean) {
            view.findViewById<View>(id).visibility = if (visible) View.VISIBLE else View.GONE
        }
        override fun padding(id: Int, top: Int, bottom: Int) = view.findViewById<View>(id).setPadding(0, top, 0, bottom)
        override fun background(res: Int) = view.setBackgroundResource(res)
        override fun heading(bitmap: Bitmap, date: String) {
            view.findViewById<ImageView>(R.id.wDateInk).apply { setImageBitmap(bitmap); contentDescription = date }
        }
        override fun bar(bitmap: Bitmap) = view.findViewById<ImageView>(R.id.wProgress).setImageBitmap(bitmap)
    }

    private fun render(quick: Boolean, mode: ThemeMode, empty: Boolean = false, compact: Boolean = false) {
        assumeEnabled()
        val night = mode.nightOverride == true
        val width = if (compact) (if (quick) 128 else 184) else 320
        val height = if (compact) (if (quick) 48 else 110) else if (quick) 76 else 232
        val name = (if (quick) "quick_" else "today_") + when {
            empty -> "empty"
            compact -> "compact_latin"
            else -> mode.key
        }
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).roundToInt()
        val device = if (night) dark else light
        // DeviceConfig normalizes dimensions to orientation. A portrait viewport clips
        // both sides of a landscape widget, including the quick-add button.
        val viewport = device.copy(screenWidth = dp(width + 32), screenHeight = dp(height + 32),
            orientation = com.android.resources.ScreenOrientation.LANDSCAPE)
        paparazzi.unsafeUpdateConfig(deviceConfig = viewport, theme = "Theme.Yadkar")
        val now = Calendar.getInstance().apply { clear(); set(2026, 11, 14, 10, 0) }.timeInMillis
        fun task(id: Long, label: String, minutes: Int, priority: Priority) = Task(id = id, title = label,
            dueMillis = now + minutes * 60000L, hasTime = true, priority = priority, done = empty)
        val tasks = listOf(task(1, "ارسال گزارش ماهانه", -30, Priority.URGENT),
            task(2, "جلسه با تیم طراحی", 90, Priority.HIGH), task(3, "پیاده‌روی عصرانه", 450, Priority.LOW),
            Task(id = 4, title = "مطالعه", done = true, dueMillis = now),
            Task(id = 5, title = "خرید", done = true, dueMillis = now))
        val day = WidgetDay.from(tasks, now, if (compact) Digits.LATIN else Digits.PERSIAN)
        // LayoutLib returns null from createConfigurationContext; the device above already
        // has the requested configuration. Keep the real theme overlay and widget binding.
        val configured = object : android.content.ContextWrapper(context) {
            override fun createConfigurationContext(overrideConfiguration: android.content.res.Configuration) = baseContext
        }
        val style = WidgetStyle.create(configured, Appearance(mode, if (mode == ThemeMode.AMOLED) Accent.TEAL else Accent.PURPLE))
        val root = inflate<View>(if (quick) R.layout.widget_quick else R.layout.widget_today)
        style.bind(Target(root), day, quick, width, height)
        if (!quick) root.findViewById<ListView>(R.id.wList).adapter = object : BaseAdapter() {
            override fun getCount() = day.rows.size
            override fun getItem(i: Int) = day.rows[i]
            override fun getItemId(i: Int) = getItem(i).task.id
            override fun getView(i: Int, recycled: View?, parent: ViewGroup): View {
                val row = recycled ?: paparazzi.layoutInflater.inflate(R.layout.widget_row, parent, false)
                style.bindRow(Target(row), getItem(i))
                return row
            }
        }
        check(root.findViewById<ImageView>(R.id.wDateInk).drawable != null)
        check(root.findViewById<ImageView>(R.id.wDateInk).contentDescription ==
            if (quick && width < 180) day.date.substringAfter(' ') else day.date)
        check(root.findViewById<TextView>(R.id.wDate).visibility == View.GONE)
        if (compact && !quick) {
            fun exact(dpSize: Int) = View.MeasureSpec.makeMeasureSpec(dp(dpSize), View.MeasureSpec.EXACTLY)
            root.measure(exact(width), exact(height))
            check(root.findViewById<ListView>(R.id.wList).measuredHeight >= dp(44)) {
                "The minimum Today widget must fit a full checkbox row"
            }
        }
        val frame = FrameLayout(context).apply {
            setBackgroundColor(if (night) 0xff302d3e.toInt() else 0xffe3dff2.toInt())
            addView(root, FrameLayout.LayoutParams(dp(width), dp(height), Gravity.CENTER))
        }
        shot(name, frame)
    }
    @Test fun todayLight() = render(false, ThemeMode.LIGHT)
    @Test fun todayDark() = render(false, ThemeMode.DARK)
    @Test fun todayBlack() = render(false, ThemeMode.AMOLED)
    @Test fun todayEmpty() = render(false, ThemeMode.LIGHT, empty = true)
    @Test fun quickLight() = render(true, ThemeMode.LIGHT)
    @Test fun quickDark() = render(true, ThemeMode.DARK)
    @Test fun quickBlack() = render(true, ThemeMode.AMOLED)
    @Test fun quickEmpty() = render(true, ThemeMode.LIGHT, empty = true)
    @Test fun smallToday() = render(false, ThemeMode.LIGHT, compact = true)
    @Test fun smallQuick() = render(true, ThemeMode.LIGHT, compact = true)
}
