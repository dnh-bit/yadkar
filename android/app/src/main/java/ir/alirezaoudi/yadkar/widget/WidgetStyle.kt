package ir.alirezaoudi.yadkar.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import com.google.android.material.R.attr
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Appearance
import ir.alirezaoudi.yadkar.data.ThemeMode
import ir.alirezaoudi.yadkar.ui.AppearancePanel
import ir.alirezaoudi.yadkar.ui.Format
import ir.alirezaoudi.yadkar.ui.themeColor

/** The same binding instructions drive launcher RemoteViews and the layout-only render tests. */
internal interface WidgetTarget {
    fun text(id: Int, value: String, color: Int, sp: Float)
    fun tint(id: Int, color: Int)
    fun show(id: Int, visible: Boolean)
    fun padding(id: Int, top: Int, bottom: Int)
    fun background(res: Int)
    fun heading(bitmap: Bitmap, date: String)
    fun bar(bitmap: Bitmap)
}

internal class RemoteTarget(val views: RemoteViews) : WidgetTarget {
    override fun text(id: Int, value: String, color: Int, sp: Float) {
        views.setTextViewText(id, value)
        views.setTextColor(id, color)
        views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp)
    }
    override fun tint(id: Int, color: Int) = views.setInt(id, "setColorFilter", color)
    override fun show(id: Int, visible: Boolean) = views.setViewVisibility(id, if (visible) View.VISIBLE else View.GONE)
    override fun padding(id: Int, top: Int, bottom: Int) = views.setViewPadding(id, 0, top, 0, bottom)
    override fun background(res: Int) = views.setInt(R.id.wCard, "setBackgroundResource", res)
    override fun heading(bitmap: Bitmap, date: String) {
        views.setImageViewBitmap(R.id.wDateInk, bitmap)
        views.setContentDescription(R.id.wDateInk, date)
    }
    override fun bar(bitmap: Bitmap) = views.setImageViewBitmap(R.id.wProgress, bitmap)
}

internal class WidgetStyle private constructor(private val ctx: Context, private val backgroundRes: Int) {
    private val ink = ctx.themeColor(attr.colorOnSurface)
    private val subtle = ctx.themeColor(attr.colorOnSurfaceVariant)
    private val accent = ctx.themeColor(attr.colorPrimary)
    private val container = ctx.themeColor(attr.colorPrimaryContainer)
    private val onContainer = ctx.themeColor(attr.colorOnPrimaryContainer)
    private val chip = ColorUtils.blendARGB(ctx.themeColor(attr.colorSurface), container, .52f)

    fun bind(target: WidgetTarget, day: WidgetDay, quick: Boolean, width: Int, height: Int) = with(target) {
        // At 110dp reserve a full 44dp row before distributing spare space to the header and footer.
        if (!quick) {
            val extra = (height - 110).coerceIn(0, 30)
            fun px(dp: Int) = (dp * ctx.resources.displayMetrics.density + .5f).toInt()
            padding(R.id.wHeader, px(1 + extra / 3), px(extra / 5))
            padding(R.id.wAdd, px(extra / 10), px(1 + extra / 4))
        }
        val small = width < 238
        val tiny = quick && width < 180
        background(backgroundRes)
        show(R.id.wCalendar, !small)
        tint(R.id.wCalendar, accent)
        val date = if (tiny) day.date.substringAfter(' ') else day.date
        val dateSize = when { tiny -> 13f; small -> 15f; quick -> 19f; else -> 18f }
        val headingInk = try { ctx.dateInk(date, ink, dateSize) } catch (_: RuntimeException) { null }
        show(R.id.wDateInk, headingInk != null)
        show(R.id.wDate, headingInk == null)
        if (headingInk != null) heading(headingInk, date) else text(R.id.wDate, date, ink, dateSize)
        val remaining = day.digits.format(day.rows.size.toString())
        if (quick) {
            val label = when {
                tiny -> ctx.getString(R.string.widget_short_left, remaining)
                day.rows.isEmpty() -> ctx.getString(R.string.widget_clear)
                else -> ctx.getString(R.string.widget_left, remaining)
            }
            text(R.id.wCount, label, subtle, if (tiny) 10f else 12f)
            tint(R.id.wAddBg, accent)
            tint(R.id.wPlus, if (ColorUtils.calculateLuminance(accent) < .32) -1 else ctx.themeColor(attr.colorOnPrimary))
        } else {
            val label = if (small) R.string.widget_short_progress else R.string.widget_progress
            val count = ctx.getString(label, day.done.toString(), day.total.toString())
            text(R.id.wCount, day.digits.format(count), subtle, if (small) 11f else 12f)
            bar(progress(day.percent))
            tint(R.id.wAddBg, container)
            tint(R.id.wPlus, onContainer)
            text(R.id.wAddText, ctx.getString(R.string.widget_add), onContainer, 14f)
            tint(R.id.wArt, accent)
            val empty = if (day.total == 0) R.string.widget_free else R.string.widget_finished
            text(R.id.wSuccess, ctx.getString(empty), ink, if (small) 11f else 14f)
            show(R.id.wEmpty, day.rows.isEmpty())
            show(R.id.wList, day.rows.isNotEmpty())
        }
    }

    fun bindRow(target: WidgetTarget, row: WidgetDay.Row) = with(target) {
        val late = row.overdue
        val warning = ctx.getColor(R.color.priority_urgent)
        tint(R.id.wPriority, Format.priorityColor(ctx, row.task.priority))
        tint(R.id.wCheck, if (late) warning else accent)
        text(R.id.wTitle, row.task.title, ink, 14f)
        show(R.id.wChip, late || row.time != null)
        tint(R.id.wChipBg, if (late) ctx.getColor(R.color.priority_urgent_container) else chip)
        val label = row.time ?: if (late) ctx.getString(R.string.widget_late) else ""
        text(R.id.wTime, label, if (late) warning else onContainer, 12f)
    }

    // ProgressBar tint setters aren't remotely callable on older launchers. Only rasterize
    // this narrow strip; all text and hit targets remain native, independently scalable views.
    private fun progress(percent: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(900, 12, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = container }
        canvas.drawRoundRect(0f, 0f, 900f, 12f, 6f, 6f, paint)
        paint.color = accent
        if (percent > 0) canvas.drawRoundRect(900f - percent * 9f, 0f, 900f, 12f, 6f, 6f, paint)
        return bitmap
    }

    companion object {
        fun create(ctx: Context, appearance: Appearance = Appearance.load(ctx)): WidgetStyle {
            val config = Configuration(ctx.resources.configuration)
            val night = appearance.mode.nightOverride ?: ((config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)
            val mode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode
            val themed = ContextThemeWrapper(ctx.createConfigurationContext(config), R.style.Theme_Yadkar)
            AppearancePanel.applyTheme(themed, appearance)
            return WidgetStyle(themed, when {
                appearance.mode == ThemeMode.AMOLED -> R.drawable.widget_black
                night -> R.drawable.widget_dark
                else -> R.drawable.widget_light
            })
        }
    }
}
