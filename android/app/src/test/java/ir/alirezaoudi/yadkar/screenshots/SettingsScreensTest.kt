package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import ir.alirezaoudi.yadkar.R
import org.junit.Test

/** Settings and reminder health — the two screens users open when reminders misbehave. */
class SettingsScreensTest : ScreenshotTestBase() {

    @Test
    fun settings_light() {
        assumeEnabled()
        shot("settings_light", ScreenFillerScreens.settings(inflate<View>(R.layout.activity_settings)))
    }

    @Test
    fun settings_dark() {
        assumeEnabled()
        shotDark("settings_dark") {
            ScreenFillerScreens.settings(inflate<View>(R.layout.activity_settings))
        }
    }

    @Test
    fun reminder_health_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shot(
            "reminder_health_light",
            ScreenFillerScreens.reminderHealth(
                inflate<View>(R.layout.activity_reminder_health),
                Samples.tasks(now),
                now,
            ),
        )
    }

    @Test
    fun reminder_health_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotDark("reminder_health_dark") {
            ScreenFillerScreens.reminderHealth(
                inflate<View>(R.layout.activity_reminder_health),
                Samples.tasks(now),
                now,
            )
        }
    }
}
