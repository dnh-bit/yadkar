package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import ir.alirezaoudi.yadkar.R
import org.junit.Test

/**
 * The «کارها» and «امروز» tabs: full list, empty state, and both themes.
 *
 * The screens are the production `fragment_tasks.xml`, filled with the same strings and the same
 * `TaskCardAdapter` the fragment uses.
 */
class TasksScreensTest : ScreenshotTestBase() {

    @Test
    fun tasks_full_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shot("tasks_full_light", tasksView(now))
    }

    @Test
    fun tasks_full_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotDark("tasks_full_dark") { tasksView(now) }
    }

    @Test
    fun tasks_today_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shot("tasks_today_light") {
            ScreenFiller.todayScreen(inflate<View>(R.layout.fragment_tasks), Samples.tasks(now), now)
        }
    }

    @Test
    fun tasks_today_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotDark("tasks_today_dark") {
            ScreenFiller.todayScreen(inflate<View>(R.layout.fragment_tasks), Samples.tasks(now), now)
        }
    }

    @Test
    fun tasks_empty_light() {
        assumeEnabled()
        shot("tasks_empty_light") { ScreenFiller.tasksEmpty(inflate<View>(R.layout.fragment_tasks)) }
    }

    @Test
    fun tasks_empty_dark() {
        assumeEnabled()
        shotDark("tasks_empty_dark") { ScreenFiller.tasksEmpty(inflate<View>(R.layout.fragment_tasks)) }
    }

    private fun tasksView(now: Long): View =
        ScreenFiller.tasksScreen(
            inflate<View>(R.layout.fragment_tasks),
            Samples.tasks(now),
            R.string.tab_tasks,
            now,
        )
}
