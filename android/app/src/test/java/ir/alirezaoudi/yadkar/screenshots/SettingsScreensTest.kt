package ir.alirezaoudi.yadkar.screenshots

import android.view.View
import ir.alirezaoudi.yadkar.R
import org.junit.Test

/** Settings and reminder health — the two screens users open when reminders misbehave. */
class SettingsScreensTest : ScreenshotTestBase() {

    @Test
    fun settings_light() {
        assumeEnabled()
        shotFull("settings_light") { ScreenFillerScreens.settings(inflate<View>(R.layout.activity_settings)) }
    }

    @Test
    fun settings_dark() {
        assumeEnabled()
        shotFullDark("settings_dark") {
            ScreenFillerScreens.settings(inflate<View>(R.layout.activity_settings))
        }
    }

    /** No key on the device: one primary action, nothing else. */
    @Test
    fun agent_dialog_light() {
        assumeEnabled()
        shotFull("agent_dialog_light") {
            ScreenFillerScreens.agentDialog(
                inflate<View>(R.layout.dialog_agent_api, matchHeight = false),
                hasKey = false,
            )
        }
    }

    @Test
    fun agent_dialog_dark() {
        assumeEnabled()
        shotFullDark("agent_dialog_dark") {
            ScreenFillerScreens.agentDialog(
                inflate<View>(R.layout.dialog_agent_api, matchHeight = false),
                hasKey = false,
            )
        }
    }

    /** Key present, still masked: show/copy as secondary, new key, and the red revoke link. */
    @Test
    fun agent_dialog_registered_light() {
        assumeEnabled()
        shotFull("agent_dialog_registered_light") {
            ScreenFillerScreens.agentDialog(
                inflate<View>(R.layout.dialog_agent_api, matchHeight = false),
                hasKey = true,
            )
        }
    }

    /** Straight after creation: the raw key once, its copy button and the safe-keeping warning. */
    @Test
    fun agent_dialog_new_key_light() {
        assumeEnabled()
        shotFull("agent_dialog_new_key_light") {
            ScreenFillerScreens.agentDialog(
                inflate<View>(R.layout.dialog_agent_api, matchHeight = false),
                hasKey = true,
                freshKey = true,
            )
        }
    }

    /** Same registered state in the night theme — the URL label fix must hold in both. */
    @Test
    fun agent_dialog_registered_dark() {
        assumeEnabled()
        shotFullDark("agent_dialog_registered_dark") {
            ScreenFillerScreens.agentDialog(
                inflate<View>(R.layout.dialog_agent_api, matchHeight = false),
                hasKey = true,
            )
        }
    }

    /** Fresh-key state in the night theme. */
    @Test
    fun agent_dialog_new_key_dark() {
        assumeEnabled()
        shotFullDark("agent_dialog_new_key_dark") {
            ScreenFillerScreens.agentDialog(
                inflate<View>(R.layout.dialog_agent_api, matchHeight = false),
                hasKey = true,
                freshKey = true,
            )
        }
    }

    @Test
    fun reminder_health_light() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotFull("reminder_health_light") {
            ScreenFillerScreens.reminderHealth(
                inflate<View>(R.layout.activity_reminder_health),
                Samples.tasks(now),
                now,
            )
        }
    }

    @Test
    fun reminder_health_dark() {
        assumeEnabled()
        val now = System.currentTimeMillis()
        shotFullDark("reminder_health_dark") {
            ScreenFillerScreens.reminderHealth(
                inflate<View>(R.layout.activity_reminder_health),
                Samples.tasks(now),
                now,
            )
        }
    }
}
