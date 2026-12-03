package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Jalali
import org.junit.Test
import java.util.Calendar

/**
 * The Jalali month calendar: dots on busy days, today ringed, another day selected so the
 * "selected" style and the agenda are both visible.
 */
class CalendarScreensTest : ScreenshotTestBase() {

    @Test
    fun calendar_month_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shot(
            "calendar_month_light",
            ScreenFillerScreens.calendar(
                inflate<View>(R.layout.fragment_calendar),
                Samples.tasks(now),
                selectedDay = pickBusyDay(now),
                now = now,
            ),
        )
    }

    @Test
    fun calendar_month_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotDark("calendar_month_dark") {
            ScreenFillerScreens.calendar(
                inflate<View>(R.layout.fragment_calendar),
                Samples.tasks(now),
                selectedDay = pickBusyDay(now),
                now = now,
            )
        }
    }

    @Test
    fun calendar_empty_day() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        // A day with no task at all: the agenda shows its empty artwork.
        shot(
            "calendar_empty_day",
            ScreenFillerScreens.calendar(
                inflate<View>(R.layout.fragment_calendar),
                Samples.tasks(now),
                selectedDay = pickFreeDay(now),
                now = now,
            ),
        )
    }

    /**
     * A day of the current Jalali month that really carries a sample task, derived from the same
     * `dueMillis` the calendar dots are built from.
     */
    private fun pickBusyDay(now: Long): Int {
        val todayJalali = todayOfMonth(now)
        val jy = monthOf(now)[0]
        val jm = monthOf(now)[1]
        val busy = Samples.tasks(now)
            .mapNotNull { it.dueMillis }
            .map { jdn(it) }
            .filter { it != Jalali.j2d(jy, jm, todayJalali) }
            .map { Jalali.d2j(it) }
            .filter { it[0] == jy && it[1] == jm }
            .map { it[2] }
            .toSet()
        return busy.firstOrNull() ?: todayJalali
    }

    private fun pickFreeDay(now: Long): Int {
        val busy = Samples.tasks(now)
            .mapNotNull { it.dueMillis }
            .map { jdn(it) }
            .map { Jalali.d2j(it) }
            .filter { it[0] == monthOf(now)[0] && it[1] == monthOf(now)[1] }
            .map { it[2] }
            .toSet()
        return currentMonthDays(now).firstOrNull { it !in busy } ?: 1
    }

    private fun jdn(ms: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 12) }
        return Jalali.g2d(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    private fun monthOf(now: Long): IntArray {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val j = Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        return intArrayOf(j[0], j[1])
    }

    private fun currentMonthDays(now: Long): List<Int> {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val j = Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        return (1..Jalali.monthLength(j[0], j[1])).toList()
    }

    private fun todayOfMonth(now: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        return Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))[2]
    }
}
