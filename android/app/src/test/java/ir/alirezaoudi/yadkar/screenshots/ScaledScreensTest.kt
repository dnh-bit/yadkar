package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Jalali
import java.util.Calendar
import org.junit.Test

/**
 * Every screen at 1.3× font size, light and dark.
 *
 * The app has its own text-scale setting, but the phone's system font size stacks on top of it,
 * and that is where layouts break: text grows while paddings, fixed row heights and single-line
 * chip rows do not. Each of these shots renders one whole screen at the larger size so a
 * clipped label or an overlapping row is visible instead of being reported by a user.
 *
 * The set is deliberately complete rather than curated: a screen that keeps a defect out of the
 * samples would also keep it out of the pair that could have caught it.
 */
class ScaledScreensTest : ScreenshotTestBase() {

    @Test
    fun tasks_scaled_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotScaled("tasks_scaled_light") { ScreenFiller.tasksScreen(inflate(R.layout.fragment_tasks), samples(now), R.string.tab_tasks, now, grouped = true) }
    }

    @Test
    fun tasks_scaled_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotScaled("tasks_scaled_dark", dark = true) { ScreenFiller.tasksScreen(inflate(R.layout.fragment_tasks), samples(now), R.string.tab_tasks, now, grouped = true) }
    }

    @Test
    fun calendar_scaled_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotScaled(
            "calendar_scaled_light",
            tallScreen = true,
        ) { ScreenFillerScreens.calendar(inflate(R.layout.fragment_calendar), Samples.tasks(now), selectedDay = busyDay(now), now = now) }
    }

    @Test
    fun calendar_scaled_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotScaled(
            "calendar_scaled_dark",
            dark = true,
            tallScreen = true,
        ) { ScreenFillerScreens.calendar(inflate(R.layout.fragment_calendar), Samples.tasks(now), selectedDay = busyDay(now), now = now) }
    }

    @Test
    fun sheet_scaled_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotScaled(
            "sheet_scaled_light",
            tallScreen = true,
        ) { ScreenFillerScreens.editSheet(inflate(R.layout.sheet_edit_task), Samples.tasks(now).first(), now) }
    }

    @Test
    fun sheet_scaled_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotScaled(
            "sheet_scaled_dark",
            dark = true,
            tallScreen = true,
        ) { ScreenFillerScreens.editSheet(inflate(R.layout.sheet_edit_task), Samples.tasks(now).first(), now) }
    }

    @Test
    fun stats_scaled_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotScaled(
            "stats_scaled_light",
            tallScreen = true,
        ) { ScreenFillerScreens.stats(inflate(R.layout.fragment_stats), Samples.statsTasks(now), now) }
    }

    @Test
    fun stats_scaled_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotScaled(
            "stats_scaled_dark",
            dark = true,
            tallScreen = true,
        ) { ScreenFillerScreens.stats(inflate(R.layout.fragment_stats), Samples.statsTasks(now), now) }
    }

    @Test
    fun settings_scaled_light() {
        assumeEnabled()
        shotScaled(
            "settings_scaled_light",
            tallScreen = true,
        ) { ScreenFillerScreens.settings(inflate(R.layout.activity_settings)) }
    }

    @Test
    fun settings_scaled_dark() {
        assumeEnabled()
        shotScaled(
            "settings_scaled_dark",
            dark = true,
            tallScreen = true,
        ) { ScreenFillerScreens.settings(inflate(R.layout.activity_settings)) }
    }

    @Test
    fun reminder_health_scaled_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotScaled(
            "reminder_health_scaled_light",
            tallScreen = true,
        ) { ScreenFillerScreens.reminderHealth(inflate(R.layout.activity_reminder_health), Samples.tasks(now), now) }
    }

    @Test
    fun reminder_health_scaled_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotScaled(
            "reminder_health_scaled_dark",
            dark = true,
            tallScreen = true,
        ) { ScreenFillerScreens.reminderHealth(inflate(R.layout.activity_reminder_health), Samples.tasks(now), now) }
    }

    /** Cards with coloured tags at 130% — the chip is where a palette meets a small row. */
    @Test
    fun tag_cards_scaled_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotScaled("tag_cards_scaled_light") { ScreenFiller.cardColumn(context, Samples.coloredTagTasks(now), Samples.tagColors) }
    }

    @Test
    fun tag_cards_scaled_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotScaled("tag_cards_scaled_dark", dark = true) { ScreenFiller.cardColumn(context, Samples.coloredTagTasks(now), Samples.tagColors) }
    }

    /** A day-of-month in the current Jalali month that actually has a task, else today. */
    private fun busyDay(now: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val today = Jalali.toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        val jy = today[0]
        val jm = today[1]
        return Samples.tasks(now)
            .mapNotNull { it.dueMillis }
            .map { ms ->
                val d = Calendar.getInstance().apply { timeInMillis = ms }
                Jalali.toJalali(d.get(Calendar.YEAR), d.get(Calendar.MONTH) + 1, d.get(Calendar.DAY_OF_MONTH))
            }
            .filter { it[0] == jy && it[1] == jm }
            .map { it[2] }
            .firstOrNull { it != today[2] }
            ?: today[2]
    }

    /** A long day name in the calendar header is the widest text the app renders. */
    private fun samples(now: Long): List<ir.alirezaoudi.yadkar.data.Task> {
        val start = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return Samples.tasks(now).mapIndexed { i, t -> if (i == 0) t.copy(dueMillis = start) else t }
    }
}
