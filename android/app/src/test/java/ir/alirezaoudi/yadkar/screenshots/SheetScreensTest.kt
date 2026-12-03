package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import ir.alirezaoudi.yadkar.R
import org.junit.Test

/** The create/edit task bottom sheet, empty (create) and filled (edit). */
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
}
