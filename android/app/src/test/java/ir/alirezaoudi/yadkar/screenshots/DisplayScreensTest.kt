package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Density
import ir.alirezaoudi.yadkar.data.DisplayPrefs
import ir.alirezaoudi.yadkar.data.Subtask
import ir.alirezaoudi.yadkar.data.Task
import org.junit.Test
import java.util.Calendar

/**
 * The display settings, rendered. Density and text scale both change what the card can hold, so
 * each shot uses the same task set and only the setting differs — that is what makes the pair
 * comparable in review.
 */
class DisplayScreensTest : ScreenshotTestBase() {

    @Test fun density_compact_light() {
        assumeEnabled()
        shot("density_compact_light", view(DisplayPrefs(density = Density.COMPACT)))
    }

    @Test fun density_compact_dark() {
        assumeEnabled()
        shotDark("density_compact_dark") { view(DisplayPrefs(density = Density.COMPACT)) }
    }

    @Test fun density_large_light() {
        assumeEnabled()
        shot("density_large_light", view(DisplayPrefs(density = Density.LARGE)))
    }

    @Test fun density_large_dark() {
        assumeEnabled()
        shotDark("density_large_dark") { view(DisplayPrefs(density = Density.LARGE)) }
    }

    /** The two extremes of the scale slider, at the normal density they are used with. */
    @Test fun text_scale_smallest_light() {
        assumeEnabled()
        shot("text_scale_85_light", view(DisplayPrefs(fontScale = 0.85f)))
    }

    @Test fun text_scale_largest_light() {
        assumeEnabled()
        shot("text_scale_130_light", view(DisplayPrefs(fontScale = 1.3f)))
    }

    /**
     * The scale extremes in the dark theme too. The smallest step is where a dimmed secondary colour
     * and small text combine, so it is worth its own frame rather than trusting the light one.
     */
    @Test fun text_scale_smallest_dark() {
        assumeEnabled()
        shotDark("text_scale_85_dark") { view(DisplayPrefs(fontScale = 0.85f)) }
    }

    @Test fun text_scale_largest_dark() {
        assumeEnabled()
        shotDark("text_scale_130_dark") { view(DisplayPrefs(fontScale = 1.3f)) }
    }

    /** Both card helpers switched off: no notes preview line and no progress chip. */
    @Test fun card_options_hidden_light() {
        assumeEnabled()
        shot(
            "card_options_hidden_light",
            view(DisplayPrefs(showNotes = false, showSubtaskProgress = false)),
        )
    }

    /**
     * The «گذشته» section on its own. In the full grouped render it falls below the fold, so this
     * shot starts the list with overdue work to make that header reviewable.
     */
    @Test fun section_past_light() {
        assumeEnabled()
        shot("section_past_light") { groupedView(onlyPast = true) }
    }

    @Test fun section_past_dark() {
        assumeEnabled()
        shotDark("section_past_dark") { groupedView(onlyPast = true) }
    }

    private fun view(prefs: DisplayPrefs): View = groupedView(prefs = prefs)

    private fun groupedView(prefs: DisplayPrefs = DisplayPrefs(), onlyPast: Boolean = false): View {
        val now = System.currentTimeMillis()
        val tasks = if (onlyPast) {
            listOf(
                sample(1, "دفترچهٔ تمرین عقب‌افتاده", day(now, -3), subtasks = listOf(Subtask("a", "مرور", true), Subtask("b", "تحویل"))),
                sample(2, "پیگیری قبض برق", day(now, -1)),
                sample(3, "پاسخ به ایمیل استاد", day(now, -7), subtasks = listOf(Subtask("c", "پیش‌نویس", true))),
            )
        } else {
            listOf(
                sample(1, "چک‌کردن برنامهٔ هفته", day(now, 0), subtasks = listOf(Subtask("a", "مرور", true), Subtask("b", "جلسه"))),
                sample(2, "تماس با گروه", day(now, 1)),
                sample(3, "تحویل پروژهٔ پایانی درس ریاضی", day(now, 4), subtasks = listOf(Subtask("c", "فصل ۴", true), Subtask("d", "فصل ۵"), Subtask("e", "بارگذاری"))),
            )
        }
        return ScreenFiller.tasksScreen(
            inflate(R.layout.fragment_tasks),
            tasks,
            R.string.tab_tasks,
            now,
            grouped = true,
            display = prefs,
        )
    }

    private fun sample(id: Long, title: String, due: Long?, done: Boolean = false, subtasks: List<Subtask> = emptyList()) =
        Task(id = id, title = title, notes = "یادداشت کوتاه برای این کار", dueMillis = due, done = done, subtasks = subtasks)

    private fun day(now: Long, offset: Int, hour: Int = 12): Long = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, offset)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
