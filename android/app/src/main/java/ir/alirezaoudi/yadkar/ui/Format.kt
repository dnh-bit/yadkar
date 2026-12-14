package ir.alirezaoudi.yadkar.ui

import android.content.Context
import android.content.res.ColorStateList
import androidx.core.content.ContextCompat
import com.google.android.material.R.attr
import com.google.android.material.chip.Chip
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Jalali
import ir.alirezaoudi.yadkar.data.Priority
import ir.alirezaoudi.yadkar.data.Stats
import ir.alirezaoudi.yadkar.data.Task
import java.util.Calendar

/**
 * Presentation helpers: Persian digits, Jalali labels and the brand colour mapping.
 * Pure display code — no scheduling or persistence here.
 */
object Format {

    // Initialized before activity inflation. Broadcast receivers read their own fresh snapshot.
    @Volatile var display = ir.alirezaoudi.yadkar.data.PersianDisplay()
    fun fa(value: String): String = display.digits.format(value)

    fun fa(value: Int): String = fa(value.toString())

    fun priorityColor(ctx: Context, p: Priority): Int = ContextCompat.getColor(
        ctx,
        when (p) {
            Priority.NONE -> R.color.priority_none
            Priority.LOW -> R.color.priority_low
            Priority.MEDIUM -> R.color.priority_medium
            Priority.HIGH -> R.color.priority_high
            Priority.URGENT -> R.color.priority_urgent
        }
    )

    fun priorityContainer(ctx: Context, p: Priority): Int = ContextCompat.getColor(
        ctx,
        when (p) {
            Priority.NONE -> R.color.priority_none_container
            Priority.LOW -> R.color.priority_low_container
            Priority.MEDIUM -> R.color.priority_medium_container
            Priority.HIGH -> R.color.priority_high_container
            Priority.URGENT -> R.color.priority_urgent_container
        }
    )

    fun priorityLabel(ctx: Context, p: Priority): String? = when (p) {
        Priority.NONE -> null
        Priority.LOW -> ctx.getString(R.string.priority_low)
        Priority.MEDIUM -> ctx.getString(R.string.priority_medium)
        Priority.HIGH -> ctx.getString(R.string.priority_high)
        Priority.URGENT -> ctx.getString(R.string.priority_urgent)
    }

    private fun cal(ms: Long): Calendar = Calendar.getInstance().apply { timeInMillis = ms }

    fun isSameDay(a: Long, b: Long): Boolean = Stats.dayKey(a) == Stats.dayKey(b)

    /** "۱۲ آذر" */
    fun jalaliShort(ms: Long): String {
        val c = cal(ms)
        val j = Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        return fa("${j[2]} ${Jalali.MONTHS_FA[j[1] - 1]}")
    }

    /** "چهارشنبه ۱۲ آذر" */
    fun jalaliLong(ms: Long, digits: ir.alirezaoudi.yadkar.data.Digits = display.digits): String {
        val c = cal(ms)
        val j = Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        val weekday = c.get(Calendar.DAY_OF_WEEK) % 7
        return digits.format("${Jalali.WEEKDAYS_FA[weekday]} ${j[2]} ${Jalali.MONTHS_FA[j[1] - 1]}")
    }

    /** "آذر ۱۴۰۵" */
    fun jalaliMonthTitle(jy: Int, jm: Int): String = fa("${Jalali.MONTHS_FA[jm - 1]} $jy")

    /** "۱۴:۳۰" */
    /**
     * Always "HH:MM" in Persian digits. [clock] drops the minutes when they are zero, which is
     * fine next to a "Time" label but reads as a bare mystery number on a task card chip.
     */
    fun clockWithMinutes(ms: Long, digits: ir.alirezaoudi.yadkar.data.Digits = display.digits): String {
        val c = cal(ms)
        return digits.format("%02d:%02d".format(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)))
    }

    fun clock(ms: Long): String {
        val c = cal(ms)
        val h = c.get(Calendar.HOUR_OF_DAY)
        val m = c.get(Calendar.MINUTE)
        return fa(if (m == 0) "$h" else "%02d:%02d".format(h, m))
    }

    /** Due-date pill text: امروز / فردا / ۱۲ آذر */
    fun dueDateLabel(ctx: Context, task: Task, now: Long = System.currentTimeMillis()): String? {
        val due = task.dueMillis ?: return null
        return when {
            isSameDay(due, now) -> ctx.getString(R.string.date_today)
            isSameDay(due, now + 24 * 60 * 60 * 1000L) -> ctx.getString(R.string.date_tomorrow)
            else -> jalaliShort(due)
        }
    }

    fun dueTint(ctx: Context, task: Task, now: Long = System.currentTimeMillis()): Pair<Int, Int> {
        val due = task.dueMillis ?: return pair(ctx, R.color.priority_none_container, R.color.priority_none)
        return when {
            task.done -> pair(ctx, R.color.priority_low_container, R.color.status_done)
            task.isOverdue -> pair(ctx, R.color.priority_urgent_container, R.color.priority_urgent)
            isSameDay(due, now) -> ctx.themeColor(attr.colorPrimaryContainer) to
                ctx.themeColor(attr.colorOnPrimaryContainer)
            else -> pair(ctx, R.color.priority_none_container, R.color.priority_none)
        }
    }

    private fun pair(ctx: Context, bg: Int, fg: Int): Pair<Int, Int> =
        ContextCompat.getColor(ctx, bg) to ContextCompat.getColor(ctx, fg)

    fun applyChip(chip: Chip, background: Int, foreground: Int) {
        chip.chipBackgroundColor = ColorStateList.valueOf(background)
        chip.setTextColor(foreground)
        chip.chipStrokeWidth = 0f
    }
}
