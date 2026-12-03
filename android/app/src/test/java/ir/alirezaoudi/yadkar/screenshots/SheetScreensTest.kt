package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.ui.DateGrid
import org.junit.Test

/** The create/edit task bottom sheet, empty (create) and filled (edit), plus the new pickers. */
class SheetScreensTest : ScreenshotTestBase() {

    @Test
    fun sheet_create_light() {
        assumeEnabled()
        shot("sheet_create_light", ScreenFillerScreens.editSheet(inflate<View>(R.layout.sheet_edit_task), null))
    }

    @Test
    fun sheet_edit_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shot(
            "sheet_edit_light",
            ScreenFillerScreens.editSheet(
                inflate<View>(R.layout.sheet_edit_task),
                Samples.tasks(now).first(),
                now,
            ),
        )
    }

    @Test
    fun sheet_edit_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotDark("sheet_edit_dark") {
            ScreenFillerScreens.editSheet(
                inflate<View>(R.layout.sheet_edit_task),
                Samples.tasks(now).first(),
                now,
            )
        }
    }

    /** Jalali date picker: selected day filled, today ringed, Persian digits. */
    @Test
    fun picker_date_light() {
        assumeEnabled()
        val today = DateGrid.jdnOf(System.currentTimeMillis())
        shot(
            "picker_date_light",
            ScreenFillerScreens.datePickerSheet(
                inflate<View>(R.layout.sheet_pick_date, matchHeight = false),
                today + 4,
                today,
            ),
        )
    }

    @Test
    fun picker_date_dark() {
        assumeEnabled()
        val today = DateGrid.jdnOf(System.currentTimeMillis())
        shotDark("picker_date_dark") {
            ScreenFillerScreens.datePickerSheet(
                inflate<View>(R.layout.sheet_pick_date, matchHeight = false),
                today + 4,
                today,
            )
        }
    }

    /** Branded clock: no teal, no Latin digits, no Cancel/OK. */
    @Test
    fun picker_time_light() {
        assumeEnabled()
        shot(
            "picker_time_light",
            ScreenFillerScreens.timePickerSheet(
                inflate<View>(R.layout.sheet_pick_time, matchHeight = false),
                14,
                30,
            ),
        )
    }

    @Test
    fun picker_reminder_light() {
        assumeEnabled()
        shot(
            "picker_reminder_light",
            ScreenFillerScreens.reminderSheet(
                inflate<View>(R.layout.sheet_pick_reminder, matchHeight = false),
                15,
            ),
        )
    }
}
