package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import android.view.ViewGroup
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.Digits
import ir.alirezaoudi.yadkar.data.PersianDisplay
import ir.alirezaoudi.yadkar.data.WeekStart
import ir.alirezaoudi.yadkar.ui.Format
import org.junit.After
import org.junit.Test

class StageBScreensTest : ScreenshotTestBase() {
    private val previous = Format.display
    @After fun reset() { Format.display = previous }

    @Test fun nagSettings() {
        assumeEnabled()
        Format.display = PersianDisplay()
        shot("nag_settings") {
            val root = ScreenFillerScreens.settings(inflate(R.layout.activity_settings))
            // Show the reminder section at the top, without depending on LayoutLib scrolling.
            val content = (root as ViewGroup).getChildAt(0) as ViewGroup
            val swipeCard = root.findViewById<View>(R.id.groupSwipe).parent as View
            for (i in 0..content.indexOfChild(swipeCard)) content.getChildAt(i).visibility = View.GONE
            root
        }
    }

    @Test fun sundayCalendar() {
        assumeEnabled()
        Format.display = PersianDisplay(week = WeekStart.SUNDAY)
        val now = System.currentTimeMillis()
        shot("calendar_sunday") {
            ScreenFillerScreens.calendar(inflate(R.layout.fragment_calendar), Samples.tasks(now), now = now)
        }
    }

    @Test fun latinTasks() {
        assumeEnabled()
        Format.display = PersianDisplay(digits = Digits.LATIN)
        shot("tasks_latin") {
            ScreenFiller.tasksScreen(inflate(R.layout.fragment_tasks), Samples.tasks(), R.string.tab_tasks, grouped = true)
        }
    }
}
