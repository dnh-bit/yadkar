package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Subtask
import ir.alirezaoudi.yadkar.data.Task
import ir.alirezaoudi.yadkar.data.TaskSection
import org.junit.Test
import java.util.Calendar

/** Visual checks for the grouped list and its subtask progress chips. */
class GroupedTasksScreensTest : ScreenshotTestBase() {
    @Test fun grouped_tasks_light() {
        assumeEnabled()
        shot("grouped_tasks_light") { groupedView() }
    }

    @Test fun grouped_tasks_dark() {
        assumeEnabled()
        shotDark("grouped_tasks_dark") { groupedView() }
    }

    private fun groupedView(): View {
        val now = System.currentTimeMillis()
        val tasks = listOf(
            sample(1, "امروز · چک‌کردن برنامه", day(now, 0), subtasks = listOf(Subtask("1", "جلسه", true), Subtask("2", "مرور"))),
            sample(2, "امروز · پاسخ به پیام", day(now, 0, 18)),
            sample(3, "فردا · تماس با گروه", day(now, 1), subtasks = listOf(Subtask("3", "زمان", true), Subtask("4", "موضوع"), Subtask("5", "پاسخ"))),
            sample(4, "هفتهٔ آینده", day(now, 4)),
            sample(5, "کار عقب‌افتاده", day(now, -2)),
            sample(6, "بدون تاریخ", null),
            sample(7, "انجام‌شده", day(now, -1), done = true),
        )
        return ScreenFiller.tasksScreen(
            inflate(R.layout.fragment_tasks), tasks, R.string.tab_tasks, now, grouped = true,
        )
    }

    private fun sample(id: Long, title: String, due: Long?, done: Boolean = false, subtasks: List<Subtask> = emptyList()) =
        Task(id = id, title = title, dueMillis = due, done = done, doneAt = if (done) System.currentTimeMillis() else null, subtasks = subtasks)

    private fun day(now: Long, offset: Int, hour: Int = 12): Long = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, offset)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
