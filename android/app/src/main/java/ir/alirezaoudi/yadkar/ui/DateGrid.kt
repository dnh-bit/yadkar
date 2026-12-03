package ir.alirezaoudi.yadkar.ui

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Jalali
import java.util.Calendar

/**
 * Builds the Jalali month grid used by both [JalaliDatePickerSheet] and the Paparazzi filler, so
 * the screenshot of the picker really is the same view tree the app builds.
 *
 * The parent GridLayout is pinned to `layoutDirection=ltr` and every cell is placed in an explicit
 * physical column (`6 - slot % 7`, so the Saturday column is 6 = the right edge). GridLayout does
 * not mirror its column mapping under RTL — same reason as the calendar fragment's grid.
 */
object DateGrid {

    /** Single-letter weekday labels, شنبه first (right-most column). */
    val WEEKDAY_INITIALS = listOf("ش", "ی", "د", "س", "چ", "پ", "ج")

    fun jdn(jy: Int, jm: Int, jd: Int): Int = Jalali.j2d(jy, jm, jd)

    /** Jalali [year, month, day] of a wall-clock instant. */
    fun jalaliOf(ms: Long): IntArray {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    fun jdnOf(ms: Long): Int {
        val j = jalaliOf(ms)
        return Jalali.j2d(j[0], j[1], j[2])
    }

    /** 0 = شنبه … 6 = جمعه, matching [Jalali.WEEKDAYS_FA]. */
    fun weekdayIndex(jdn: Int): Int {
        val g = Jalali.d2g(jdn)
        val c = Calendar.getInstance().apply {
            set(g[0], g[1] - 1, g[2], 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return c.get(Calendar.DAY_OF_WEEK) % 7
    }

    fun monthTitle(jy: Int, jm: Int): String = Format.jalaliMonthTitle(jy, jm)

    /** Populates the weekday strip with seven equal-weight labels. */
    fun fillWeekHeader(header: LinearLayout) {
        val ctx = header.context
        header.removeAllViews()
        for (label in WEEKDAY_INITIALS) {
            val tv = TextView(ctx).apply {
                text = label
                gravity = Gravity.CENTER
                includeFontPadding = false
                setTextColor(attrColor(ctx, R.attr.colorOnSurfaceVariant))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            header.addView(tv)
        }
    }

    /**
     * Fills [grid] with the days of [jy]/[jm]. Cells before the 1st and after the last day are
     * blank spacers so the weekday columns line up in every month.
     */
    fun render(
        grid: GridLayout,
        jy: Int,
        jm: Int,
        selectedJdn: Int?,
        todayJdn: Int,
        onPick: (Int) -> Unit,
    ) {
        val ctx = grid.context
        val inflater = LayoutInflater.from(ctx)
        val cellHeight = grid.resources.getDimensionPixelSize(R.dimen.pick_day_height)
        grid.removeAllViews()
        grid.columnCount = 7

        val leading = weekdayIndex(jdn(jy, jm, 1)) % 7
        val length = Jalali.monthLength(jy, jm)
        val rows = (leading + length + 6) / 7

        fun params(row: Int, column: Int) = GridLayout.LayoutParams(
            GridLayout.spec(row),
            GridLayout.spec(column, 1f),
        ).apply {
            width = 0
            height = cellHeight
        }

        for (slot in 0 until rows * 7) {
            val column = 6 - (slot % 7)
            val row = slot / 7
            val day = slot - leading + 1
            if (day < 1 || day > length) {
                grid.addView(View(ctx), params(row, column))
                continue
            }
            val cell = inflater.inflate(R.layout.item_pick_day, grid, false)
            val number = cell.findViewById<TextView>(R.id.dayNumber)
            val thisJdn = jdn(jy, jm, day)
            number.text = Format.fa(day)
            when {
                selectedJdn != null && thisJdn == selectedJdn -> {
                    number.setBackgroundResource(R.drawable.bg_day_selected)
                    number.setTextColor(attrColor(ctx, R.attr.colorOnPrimary))
                }
                thisJdn == todayJdn -> {
                    number.setBackgroundResource(R.drawable.bg_day_today)
                    number.setTextColor(attrColor(ctx, R.attr.colorPrimary))
                }
                else -> {
                    number.background = null
                    number.setTextColor(attrColor(ctx, R.attr.colorOnSurface))
                }
            }
            cell.isClickable = true
            cell.setOnClickListener { onPick(thisJdn) }
            grid.addView(cell, params(row, column))
        }
    }

    private fun attrColor(ctx: Context, attr: Int): Int {
        val tv = TypedValue()
        ctx.theme.resolveAttribute(attr, tv, true)
        return if (tv.resourceId != 0) ContextCompat.getColor(ctx, tv.resourceId) else tv.data
    }
}
