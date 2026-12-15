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

    @Test fun agent_reset_and_validation() {
        assumeEnabled()
        val root = inflate<View>(R.layout.dialog_agent_api, false)
        val server = ir.alirezaoudi.yadkar.data.AgentServer.stored("https://sync.example.org")
        val panel = ir.alirezaoudi.yadkar.ui.AgentServerPanel(root, server)
        val input = root.findViewById<android.widget.EditText>(R.id.etAgentServerUrl)
        input.setText("not a URL")
        check(panel.selection() == null)
        check(root.findViewById<View>(R.id.agentEditor).visibility == View.VISIBLE)
        root.findViewById<View>(R.id.agentReset).performClick()
        check(panel.selection()?.isDefault == true && input.text.isEmpty())
        // Reset is a draft; the active label changes only after save.
        val current = root.findViewById<android.widget.TextView>(R.id.agentCurrentAddress)
        check(current.text.toString() == server.url)
        panel.bind(requireNotNull(panel.selection()))
        check(current.visibility == View.GONE && current.text.isEmpty() && input.text.isEmpty())
        check(root.findViewById<android.widget.TextView>(R.id.tvAgentServerLabel).text.toString() ==
            context.getString(R.string.agent_default_server))
    }

    @Test fun agent_custom() {
        assumeEnabled()
        shotFull("agent_custom") {
            ScreenFillerScreens.agentDialog(inflate<View>(R.layout.dialog_agent_api, false), false, custom = true)
        }
    }

    @Test fun agent_tutorial() {
        assumeEnabled()
        shotFull("agent_tutorial") {
            ScreenFillerScreens.agentDialog(inflate<View>(R.layout.dialog_agent_api, false), false, tutorial = true)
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
