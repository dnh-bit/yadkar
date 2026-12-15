package ir.alirezaoudi.yadkar.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.AgentApi
import ir.alirezaoudi.yadkar.data.AgentServer
import ir.alirezaoudi.yadkar.data.Appearance
import ir.alirezaoudi.yadkar.data.SyncEngine
import ir.alirezaoudi.yadkar.data.Backup
import ir.alirezaoudi.yadkar.data.Db
import ir.alirezaoudi.yadkar.data.Density
import ir.alirezaoudi.yadkar.data.DisplayPrefs
import ir.alirezaoudi.yadkar.reminder.ReminderScheduler
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.concurrent.thread

/**
 * Settings: grouped brand rows (reminders / lists / data / agent) plus an about card.
 * Row behaviour is unchanged from the old list-of-strings version — only the shell is new.
 */
class SettingsActivity : ThemedActivity() {

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            val db = Db(this)
            val json = try {
                Backup.exportJson(db.allTasksForBackup(), tagColors = db.tagColors())
            } finally {
                db.close()
            }
            contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            Toast.makeText(this, getString(R.string.backup_export_ok), Toast.LENGTH_SHORT).show()
        }

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val text = contentResolver.openInputStream(uri)?.use { ins ->
                BufferedReader(InputStreamReader(ins, Charsets.UTF_8)).readText()
            } ?: return@registerForActivityResult
            runCatching { Backup.parseJson(text) }.onSuccess { res ->
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.backup_import_confirm_title)
                    .setMessage(Format.fa(getString(R.string.backup_import_confirm_body, res.tasks.size, res.sourceVersion)))
                    .setPositiveButton(R.string.backup_restore) { _, _ ->
                        val db = Db(this)
                        var restored = 0
                        try {
                            db.replaceAllTasks(res.tasks)
                            // Colours restore with the tasks; an older backup has none, which
                            // clears any stale palette instead of leaving orphan colours.
                            db.replaceAllTagColors(res.tagColors)
                            restored = db.countTasks()
                        } finally {
                            db.close()
                        }
                        // Restored rows get fresh local ids, so every alarm the old rows had is
                        // orphaned and nothing would ever fire. Rebuild them from the restored
                        // data, exactly as a reboot does.
                        ReminderScheduler.rescheduleAll(this)
                        ir.alirezaoudi.yadkar.widget.HomeWidgets.request(this)
                        Toast.makeText(this, Format.fa(getString(R.string.backup_import_ok, restored)), Toast.LENGTH_LONG).show()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }.onFailure {
                Toast.makeText(this, getString(R.string.backup_import_fail), Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        TaskSwipe.settings(findViewById(R.id.groupSwipe))
        AppearancePanel.bind(findViewById(R.id.groupAppearance), Appearance.load(this)) {
            Appearance.save(this, it)
        }

        findViewById<TextView>(R.id.tvVersion).text =
            getString(R.string.settings_version, Format.fa(appVersion()))

        NagPanel.bind(findViewById(R.id.settingsScroll), ir.alirezaoudi.yadkar.reminder.NagSettings.load(this)) {
            ReminderScheduler.updateNagSettings(this, it)
        }
        val reminders = findViewById<LinearLayout>(R.id.groupReminders)
        row(reminders, R.drawable.ic_bell, R.string.reminder_health, R.string.settings_health_desc) {
            startActivity(Intent(this, ReminderHealthActivity::class.java))
        }
        row(reminders, R.drawable.ic_alarm, R.string.settings_notif, R.string.settings_notif_desc) {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        }
        row(reminders, R.drawable.ic_clock, R.string.settings_exact, R.string.settings_exact_desc) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                    )
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            }
        }
        row(reminders, R.drawable.ic_check, R.string.settings_battery, R.string.settings_battery_desc) {
            try {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }

        val lists = findViewById<LinearLayout>(R.id.groupLists)
        row(lists, R.drawable.ic_tasks, R.string.projects, R.string.settings_projects_desc) {
            startActivity(Intent(this, ManageListsActivity::class.java).putExtra("mode", "projects"))
        }
        row(lists, R.drawable.ic_tune, R.string.tags_label, R.string.settings_tags_desc) {
            startActivity(Intent(this, ManageListsActivity::class.java).putExtra("mode", "tags"))
        }

        val display = findViewById<LinearLayout>(R.id.groupDisplay)
        refreshDisplayRows(display)

        val data = findViewById<LinearLayout>(R.id.groupData)
        row(data, R.drawable.ic_export, R.string.backup_export, R.string.settings_backup_export_desc) {
            exportLauncher.launch("yadkar-backup.json")
        }
        row(data, R.drawable.ic_import, R.string.backup_import, R.string.settings_backup_import_desc) {
            importLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
        }
        row(data, R.drawable.ic_clock, R.string.backup_auto, R.string.settings_backup_auto_desc) {
            showAutoBackupDialog()
        }

        val agent = findViewById<LinearLayout>(R.id.groupAgent)
        row(agent, R.drawable.ic_key, R.string.agent_api, R.string.settings_agent_desc) {
            showAgentApiDialog()
        }

        findViewById<View>(R.id.btnAbout).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_about)
                .setMessage(R.string.about_body)
                .setPositiveButton(R.string.close, null)
                .show()
        }
    }

    private fun appVersion(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    }.getOrDefault("")

    /**
     * Rebuilds the three display rows. They are rebuilt (not just re-labelled) because each row's
     * subtitle is the current value, so after a change the card shows the new setting without
     * leaving the screen.
     */
    private fun refreshDisplayRows(group: LinearLayout) {
        group.removeAllViews()
        val current = DisplayPrefs.load(this)
        val display = ir.alirezaoudi.yadkar.data.PersianDisplay.load(this)
        fun choice(title: Int, options: Int, index: Int, select: (Int) -> Unit) {
            val labels = resources.getStringArray(options)
            row(group, R.drawable.ic_tune, title, labels[index]) {
                MaterialAlertDialogBuilder(this).setTitle(title)
                    .setSingleChoiceItems(labels, index) { d, i ->
                        d.dismiss()
                        if (i != index) select(i)
                    }.setNegativeButton(R.string.close, null).show()
            }
        }
        choice(R.string.digits_title, R.array.digit_options, display.digits.ordinal) {
            display.copy(digits = ir.alirezaoudi.yadkar.data.Digits.entries[it]).save(this)
        }
        choice(R.string.week_title, R.array.week_options, display.week.ordinal) {
            display.copy(week = ir.alirezaoudi.yadkar.data.WeekStart.entries[it]).save(this)
        }

        row(group, R.drawable.ic_tune, R.string.display_density, getString(densityLabel(current.density))) {
            val labels = arrayOf(
                getString(R.string.display_density_compact),
                getString(R.string.display_density_normal),
                getString(R.string.display_density_large),
            )
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.display_density)
                .setSingleChoiceItems(labels, current.density.ordinal) { dialog, which ->
                    val next = Density.entries[which]
                    DisplayPrefs.save(this, DisplayPrefs.load(this).copy(density = next))
                    refreshDisplayRows(group)
                    dialog.dismiss()
                }
                .setNegativeButton(R.string.close, null)
                .show()
        }

        row(group, R.drawable.ic_tune, R.string.display_font_scale, fontScaleLabel(current.fontScale)) {
            showFontScaleDialog(group)
        }

        row(
            group,
            R.drawable.ic_tune,
            R.string.display_show_notes,
            getString(if (current.showNotes) R.string.display_on else R.string.display_off),
        ) {
            DisplayPrefs.save(this, DisplayPrefs.load(this).copy(showNotes = !current.showNotes))
            refreshDisplayRows(group)
        }

        row(
            group,
            R.drawable.ic_tune,
            R.string.display_show_subtasks,
            getString(if (current.showSubtaskProgress) R.string.display_on else R.string.display_off),
        ) {
            DisplayPrefs.save(
                this,
                DisplayPrefs.load(this).copy(showSubtaskProgress = !current.showSubtaskProgress),
            )
            refreshDisplayRows(group)
        }
    }

    private fun densityLabel(density: Density): Int = when (density) {
        Density.COMPACT -> R.string.display_density_compact
        Density.NORMAL -> R.string.display_density_normal
        Density.LARGE -> R.string.display_density_large
    }

    /** «۹۵٪» — one place formats the value, so the row and the picker always agree. */
    private fun fontScaleLabel(scale: Float): String =
        getString(R.string.display_font_scale_value, Format.fa(percent(scale)))

    private fun percent(scale: Float): String = ((scale * 100 + 0.5f).toInt()).toString()

    private fun showFontScaleDialog(group: LinearLayout) {
        val steps = DisplayPrefs.FONT_STEPS
        val labels = steps.map { fontScaleLabel(it) }.toTypedArray()
        val selected = steps.indexOf(DisplayPrefs.load(this).fontScale)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.display_font_scale)
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                DisplayPrefs.save(this, DisplayPrefs.load(this).copy(fontScale = steps[which]))
                refreshDisplayRows(group)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun row(
        parent: LinearLayout,
        iconRes: Int,
        titleRes: Int,
        subtitleRes: Int,
        onClick: () -> Unit
    ) = row(parent, iconRes, titleRes, getString(subtitleRes), onClick)

    /** Same row, with a value already formatted (a density name, «۹۵٪», on/off). */
    private fun row(
        parent: LinearLayout,
        iconRes: Int,
        titleRes: Int,
        subtitle: CharSequence,
        onClick: () -> Unit
    ) {
        val v = LayoutInflater.from(this).inflate(R.layout.item_setting_row, parent, false)
        v.findViewById<ImageView>(R.id.rowIcon).setImageResource(iconRes)
        v.findViewById<TextView>(R.id.rowTitle).setText(titleRes)
        v.findViewById<TextView>(R.id.rowSubtitle).apply {
            text = subtitle
            visibility = View.VISIBLE
        }
        v.setOnClickListener { onClick() }
        parent.addView(v)
    }

    private fun showAutoBackupDialog() {
        val prefs = getSharedPreferences("yadkar", MODE_PRIVATE)
        val cur = prefs.getString("auto_backup", "off") ?: "off"
        val keys = listOf("off", "daily", "weekly")
        val labels = arrayOf(
            getString(R.string.backup_auto_off),
            getString(R.string.backup_auto_daily),
            getString(R.string.backup_auto_weekly)
        )
        val sel = keys.indexOf(cur).coerceAtLeast(0)
        var picked = sel
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.backup_auto)
            .setSingleChoiceItems(labels, sel) { _, w -> picked = w }
            .setPositiveButton(R.string.save) { _, _ ->
                prefs.edit().putString("auto_backup", keys[picked]).apply()
                Toast.makeText(this, labels[picked], Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** Keep the saved endpoint separate from the editable draft and the translated label. */
    private fun showAgentApiDialog() {
        val ctx = this
        val body = LayoutInflater.from(ctx).inflate(R.layout.dialog_agent_api, null)

        fun active() = AgentServer.stored(AgentApi.serverUrl(ctx))
        val panel = AgentServerPanel(body, active())
        val status = body.findViewById<TextView>(R.id.tvAgentStatus)
        val keyView = body.findViewById<TextView>(R.id.tvAgentKey)
        val freshGroup = body.findViewById<View>(R.id.groupFreshKey)
        val freshKey = body.findViewById<TextView>(R.id.tvFreshKey)
        val freshCopy = body.findViewById<View>(R.id.btnFreshCopy)
        val register = body.findViewById<View>(R.id.btnAgentRegister)
        val rowKeyActions = body.findViewById<View>(R.id.rowKeyActions)
        val showBtn = body.findViewById<TextView>(R.id.btnAgentShow)
        val copyBtn = body.findViewById<View>(R.id.btnAgentCopy)
        val newKeyBtn = body.findViewById<View>(R.id.btnAgentNewKey)
        val promptBtn = body.findViewById<View>(R.id.btnAgentPrompt)
        val revokeBtn = body.findViewById<View>(R.id.btnAgentRevoke)

        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.agent_api)
            .setView(body)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
            .create()
        fun busy(value: Boolean) {
            for (v in listOf(register, newKeyBtn, revokeBtn, dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE))) {
                v.isEnabled = !value
            }
        }

        var revealed = false

        fun copyToClipboard(value: String, toastRes: Int = R.string.agent_copied) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("yadkar_api_key", value)
            // Hide the key and server address in the system clipboard preview.
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                clip.description.extras = android.os.PersistableBundle().apply {
                    putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            cm.setPrimaryClip(clip)
            Toast.makeText(ctx, toastRes, Toast.LENGTH_SHORT).show()
        }

        fun refreshUi() {
            val hasKey = AgentApi.isRegistered(ctx)
            val key = AgentApi.apiKey(ctx)
            status.text = getString(R.string.agent_status) + ": " +
                getString(if (hasKey) R.string.agent_registered else R.string.agent_not_registered)
            keyView.text = when {
                !hasKey -> getString(R.string.agent_no_key)
                revealed -> getString(R.string.agent_key_label) + ": " + key
                else -> getString(R.string.agent_key_label) + ": " +
                    (AgentApi.prefix(ctx).ifBlank { key.take(8) }) + "••••••••"
            }
            showBtn.setText(if (revealed) R.string.agent_hide else R.string.agent_show)

            // Right after creation the raw key box already carries its own copy button, so the
            // show/copy row stays hidden until the fresh key is dismissed.
            val freshVisible = freshGroup.visibility == View.VISIBLE
            register.visibility = if (hasKey) View.GONE else View.VISIBLE
            rowKeyActions.visibility = if (hasKey && !freshVisible) View.VISIBLE else View.GONE
            newKeyBtn.visibility = if (hasKey) View.VISIBLE else View.GONE
            revokeBtn.visibility = if (hasKey) View.VISIBLE else View.GONE
            promptBtn.visibility = if (hasKey) View.VISIBLE else View.GONE
        }

        fun registerKey(replaceExisting: Boolean) {
            val selected = panel.selection() ?: return
            if (replaceExisting && selected.url != active().url) {
                Toast.makeText(ctx, R.string.agent_save_first, Toast.LENGTH_LONG).show()
                return
            }
            val base = selected.url
            val oldKey = AgentApi.apiKey(ctx)
            val oldId = AgentApi.keyId(ctx)
            AgentApi.selectServer(ctx, selected)
            panel.bind(selected)
            busy(true)
            Toast.makeText(ctx, R.string.agent_registering, Toast.LENGTH_SHORT).show()
            thread {
                runCatching {
                    val fresh = AgentApi.bootstrap(ctx, base)
                    if (replaceExisting && oldKey.isNotBlank() && oldId.isNotBlank()) {
                        runCatching { AgentApi.revoke(ctx, base, oldKey, oldId) }
                    }
                    fresh
                }
                    .onSuccess { fresh ->
                        if (!AgentApi.saveKey(ctx, base, fresh)) {
                            runOnUiThread { busy(false); panel.bind(active()); refreshUi() }
                            return@onSuccess
                        }
                        // Fresh key: pick up whatever the agent already put on the server.
                        runCatching { SyncEngine.pull(ctx) }
                        runOnUiThread {
                            busy(false)
                            if (!dialog.isShowing || AgentApi.apiKey(ctx) != fresh.apiKey) return@runOnUiThread
                            revealed = false
                            freshKey.text = fresh.apiKey
                            freshCopy.setOnClickListener { copyToClipboard(fresh.apiKey) }
                            freshGroup.visibility = View.VISIBLE
                            refreshUi()
                        }
                    }
                    .onFailure {
                        runOnUiThread {
                            busy(false)
                            // Transport exceptions can include the server hostname or response body.
                            Toast.makeText(ctx, R.string.agent_error, Toast.LENGTH_LONG).show()
                        }
                    }
            }
        }

        fun revoke() {
            val base = active().url
            val key = AgentApi.apiKey(ctx)
            val keyId = AgentApi.keyId(ctx)
            MaterialAlertDialogBuilder(ctx)
                .setMessage(R.string.agent_revoke_confirm)
                .setPositiveButton(R.string.agent_revoke) { _, _ ->
                    busy(true)
                    thread {
                        val ok = runCatching {
                            AgentApi.revoke(ctx, base, key, keyId)
                        }.getOrDefault(false)
                        runOnUiThread {
                            busy(false)
                            if (ok && active().url == base && AgentApi.apiKey(ctx) == key) {
                                AgentApi.clearKey(ctx)
                                revealed = false
                                freshGroup.visibility = View.GONE
                                refreshUi()
                                Toast.makeText(ctx, R.string.agent_revoked, Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(ctx, R.string.agent_error, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        register.setOnClickListener { registerKey(replaceExisting = false) }
        newKeyBtn.setOnClickListener { registerKey(replaceExisting = true) }
        showBtn.setOnClickListener { revealed = !revealed; refreshUi() }
        copyBtn.setOnClickListener { copyToClipboard(AgentApi.apiKey(ctx)) }
        promptBtn.setOnClickListener {
            // Never combine a real key with a display label or an unsaved draft.
            val (base, key) = AgentApi.connection(ctx)
            copyToClipboard(getString(R.string.agent_prompt, AgentServer.stored(base).url, key), R.string.agent_prompt_copied)
        }
        revokeBtn.setOnClickListener { revoke() }
        refreshUi()
        dialog.show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val selected = panel.selection() ?: return@setOnClickListener
            fun save() {
                AgentApi.selectServer(ctx, selected)
                dialog.dismiss()
                Toast.makeText(ctx, R.string.agent_saved, Toast.LENGTH_SHORT).show()
            }
            if (AgentApi.isRegistered(ctx) && selected.url != active().url) {
                MaterialAlertDialogBuilder(ctx)
                    .setMessage(R.string.agent_change_server)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.confirm) { _, _ -> save() }
                    .show()
            } else save()
        }
    }
}
